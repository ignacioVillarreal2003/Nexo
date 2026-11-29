package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.domain.entity.Delivery;
import com.nexo.delivery.domain.entity.DeliveryRun;
import com.nexo.delivery.domain.entity.enums.DeliveryRelation;
import com.nexo.delivery.domain.entity.enums.RunTrigger;
import com.nexo.delivery.domain.selection.SelectionPolicy;
import com.nexo.delivery.domain.util.Vectors;
import com.nexo.delivery.infrastructure.client.ContentServiceClient;
import com.nexo.delivery.infrastructure.client.ContentServiceClient.Candidate;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient.DeliveryPlan;
import com.nexo.delivery.infrastructure.client.TopicServiceClient;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import com.nexo.delivery.infrastructure.repository.DeliveryRunRepository;
import com.nexo.delivery.domain.exception.ApiException;
import com.nexo.delivery.domain.exception.ErrorCode;
import com.nexo.delivery.infrastructure.repository.EmailRequestRepository;
import org.springframework.http.HttpStatus;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

/**
 * Delivers every new piece of content of the topics a user follows, continuously and without daily limits.
 * The daily email is a separate job that runs at each user's chosen hour.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class DeliveryService {

    public record UserResult(UUID userId, LocalDate date, int delivered, List<UUID> topicsWithoutContent) {

        public UserResult(UUID userId, LocalDate date, int delivered) {
            this(userId, date, delivered, List.of());
        }
    }

    private record Refresh(Instant at, List<UUID> topicsWithoutContent) {
    }

    public record RunResult(UUID runId, int users, int deliveries, int errors) {
    }

    public record EmailResult(int emailed, List<UUID> topicsWithoutContent) {
    }

    private record TopicResult(boolean hadCandidates, List<UUID> contentIds) {

        static final TopicResult NO_CANDIDATES = new TopicResult(false, List.of());
    }

    private record Choice(Candidate candidate, boolean update) {
    }

    private static final int MAXIMUM_CANDIDATES = 200;

    /** Candidates of a topic fetched once per run and shared by every user who follows it. */
    private static final class CandidateCache {
        private final Map<UUID, List<Candidate>> byTopic = new ConcurrentHashMap<>();
    }

    private final Map<UUID, Refresh> lastRefresh = new ConcurrentHashMap<>();

    private final SubscriptionServiceClient subscriptionClient;
    private final TopicServiceClient topicClient;
    private final ContentServiceClient contentClient;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryRunRepository runRepository;
    private final EmailRequestRepository emailRequestRepository;
    private final DeliveryBriefService briefService;
    private final DigestDispatchService digestDispatch;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationProperties properties;
    private final SelectionPolicy policy;
    private final ExecutorService deliveryWorkers;

    @Scheduled(cron = "${nexo.selection.schedule}", zone = "UTC")
    @SchedulerLock(name = "delivery-continuous", lockAtMostFor = "PT25M")
    public void continuousRun() {
        try {
            List<UUID> users = subscriptionClient.subscribers();
            if (!users.isEmpty()) {
                run(users, RunTrigger.SCHEDULED, false);
            }
        } catch (RuntimeException e) {
            log.error("The continuous delivery failed: {}", e.getMessage(), e);
        }
    }

    @Scheduled(cron = "${nexo.digest.schedule}", zone = "UTC")
    @SchedulerLock(name = "delivery-digest", lockAtMostFor = "PT50M")
    public void dailyDigests() {
        try {
            List<UUID> due = subscriptionClient.usersDueAt(Instant.now());
            if (!due.isEmpty()) {
                run(due, RunTrigger.SCHEDULED, true);
            }
        } catch (RuntimeException e) {
            log.error("The daily digests failed: {}", e.getMessage(), e);
        }
    }

    public RunResult runManually(UUID userId) {
        List<UUID> users = userId != null ? List.of(userId) : subscriptionClient.subscribers();
        return run(users, RunTrigger.MANUAL, false);
    }

    private RunResult run(List<UUID> userIds, RunTrigger trigger, boolean digest) {
        DeliveryRun run = DeliveryRun.start(trigger);
        CandidateCache cache = new CandidateCache();
        List<Future<UserResult>> futures = userIds.stream()
                .map(id -> deliveryWorkers.submit(() -> deliverFor(id, digest, cache)))
                .toList();
        int deliveries = 0;
        int errors = 0;
        List<String> notes = new ArrayList<>();
        for (Future<UserResult> future : futures) {
            try {
                deliveries += future.get().delivered();
            } catch (Exception e) {
                errors++;
                Throwable cause = e.getCause() == null ? e : e.getCause();
                if (notes.size() < 5) {
                    notes.add(cause.getMessage());
                }
                log.warn("Delivery to a user failed: {}", cause.getMessage());
            }
        }
        run.finish(userIds.size(), deliveries, errors, notes.isEmpty() ? null : String.join(" · ", notes));
        if (deliveries > 0 || errors > 0 || trigger != RunTrigger.SCHEDULED) {
            runRepository.save(run);
            log.info("{} delivery finished: {} users, {} items, {} errors", trigger, userIds.size(), deliveries, errors);
        }
        return new RunResult(run.getId(), userIds.size(), deliveries, errors);
    }

    public UserResult deliverFor(UUID userId) {
        return deliverFor(userId, false, new CandidateCache());
    }

    /** "Refresh my day": recomputes the delivery, but not more than once per cooldown and user. */
    public UserResult refreshFor(UUID userId) {
        Instant now = Instant.now();
        Instant cooledDown = now.minus(properties.digest().refreshCooldown());
        Refresh previous = lastRefresh.get(userId);
        if (previous != null && previous.at().isAfter(cooledDown)) {
            // Nothing is recomputed, but the caller still has to know that some topics are being collected.
            return new UserResult(userId, todayFor(userId), 0, previous.topicsWithoutContent());
        }
        lastRefresh.values().removeIf(refresh -> !refresh.at().isAfter(cooledDown));
        lastRefresh.put(userId, new Refresh(now, previous == null ? List.of() : previous.topicsWithoutContent()));
        UserResult result = deliverFor(userId);
        lastRefresh.put(userId, new Refresh(now, result.topicsWithoutContent()));
        return result;
    }

    private UserResult deliverFor(UUID userId, boolean queueDigest, CandidateCache cache) {
        DeliveryPlan plan = subscriptionClient.plan(userId);
        LocalDate today = LocalDate.now(zone(plan == null ? null : plan.timezone()));
        if (plan == null || plan.topics() == null || plan.topics().isEmpty()) {
            return new UserResult(userId, today, 0);
        }
        Map<UUID, TopicServiceClient.TopicReference> topics = topicClient.references(
                plan.topics().stream().map(SubscriptionServiceClient.PlannedTopic::topicId).toList());
        Instant historySince = Instant.now().minus(properties.selection().historyWindow());

        List<UUID> delivered = new ArrayList<>();
        List<UUID> withoutContent = new ArrayList<>();
        RuntimeException lastFailure = null;
        int failed = 0;
        for (SubscriptionServiceClient.PlannedTopic planned : plan.topics()) {
            TopicServiceClient.TopicReference topic = topics.get(planned.topicId());
            try {
                TopicResult result = deliverTopic(userId, planned.topicId(), today,
                        topic == null ? null : topic.name(), historySince, cache);
                if (!result.hadCandidates()) {
                    withoutContent.add(planned.topicId());
                }
                delivered.addAll(result.contentIds());
            } catch (RuntimeException e) {
                // One topic failing (content service down, a concurrent run delivering the same item) must not
                // leave the user without the rest of their topics or without their daily email.
                failed++;
                lastFailure = e;
                log.warn("Delivery of topic {} to {} failed: {}", planned.topicId(), userId, e.getMessage());
            }
        }

        if (!delivered.isEmpty()) {
            briefService.request(delivered.stream().distinct().toList());
        }
        if (queueDigest) {
            digestDispatch.queue(userId, today, false);
        }
        if (failed > 0 && failed == plan.topics().size()) {
            throw lastFailure;
        }
        log.debug("Delivered {} items to {}", delivered.size(), userId);
        return new UserResult(userId, today, delivered.size(), List.copyOf(withoutContent));
    }

    private TopicResult deliverTopic(UUID userId, UUID topicId, LocalDate today, String topicName,
                                     Instant historySince, CandidateCache cache) {
        List<Candidate> candidates = cache.byTopic.computeIfAbsent(topicId,
                id -> contentClient.candidates(id, MAXIMUM_CANDIDATES));
        if (candidates.isEmpty()) {
            return TopicResult.NO_CANDIDATES;
        }
        List<Choice> choices = choose(userId, candidates, historySince);
        if (choices.isEmpty()) {
            return new TopicResult(true, List.of());
        }
        List<UUID> saved = transactionTemplate.execute(status -> save(userId, topicId, topicName, today, choices));
        return new TopicResult(true, saved == null ? List.of() : saved);
    }

    private List<Choice> choose(UUID userId, List<Candidate> candidates, Instant historySince) {
        Set<UUID> alreadyDelivered = new HashSet<>(deliveryRepository.findDeliveredContentIds(userId,
                candidates.stream().map(Candidate::id).toList()));
        Map<UUID, Candidate> byId = new HashMap<>();
        List<SelectionPolicy.Candidate> pool = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (!alreadyDelivered.contains(candidate.id())) {
                byId.put(candidate.id(), candidate);
                pool.add(new SelectionPolicy.Candidate(candidate.id(), candidate.isUpdate(),
                        candidate.relatedContentId(), candidate.embedding()));
            }
        }
        return policy.select(pool, pool.size(),
                        embedding -> deliveryRepository.findMaximumSimilarity(userId, Vectors.toLiteral(embedding),
                                historySince).orElse(null),
                        contentId -> deliveryRepository.existsByUserIdAndContentId(userId, contentId))
                .stream()
                .map(selected -> new Choice(byId.get(selected.candidate().id()), selected.update()))
                .toList();
    }

    private List<UUID> save(UUID userId, UUID topicId, String topicName, LocalDate today, List<Choice> choices) {
        List<UUID> contentIds = new ArrayList<>();
        for (Choice choice : choices) {
            Candidate c = choice.candidate();
            deliveryRepository.save(Delivery.of(userId, topicId, topicName, today,
                    c.id(), c.title(), c.summary(), c.originalUrl(), c.sourceName(), c.imageUrl(),
                    c.publicationDate(), c.collectedAt(),
                    choice.update() ? DeliveryRelation.UPDATE : DeliveryRelation.NEW,
                    c.relatedContentId(), c.embedding()).withEnglish(c.titleEn(), c.summaryEn()));
            contentIds.add(c.id());
        }
        return contentIds;
    }

    public EmailResult emailDay(UUID userId) {
        if (emailRequestRepository.existsByUserIdAndOnDemandTrueAndRequestedAtAfter(userId,
                Instant.now().minus(properties.digest().onDemandCooldown()))) {
            throw new ApiException(ErrorCode.RATE_LIMITED, HttpStatus.TOO_MANY_REQUESTS,
                    "Your day was already emailed a moment ago; try again in a few minutes");
        }
        UserResult fresh = deliverFor(userId);
        List<Delivery> day = deliveryRepository.findDay(userId, fresh.date(), null);
        if (day.isEmpty()) {
            return new EmailResult(0, fresh.topicsWithoutContent());
        }
        digestDispatch.queue(userId, fresh.date(), true);
        return new EmailResult(day.size(), fresh.topicsWithoutContent());
    }

    public LocalDate todayFor(UUID userId) {
        try {
            DeliveryPlan plan = subscriptionClient.plan(userId);
            return LocalDate.now(zone(plan == null ? null : plan.timezone()));
        } catch (RuntimeException e) {
            return LocalDate.now(ZoneOffset.UTC);
        }
    }

    private static ZoneId zone(String timezone) {
        try {
            return timezone == null ? ZoneOffset.UTC : ZoneId.of(timezone);
        } catch (DateTimeException e) {
            return ZoneOffset.UTC;
        }
    }
}
