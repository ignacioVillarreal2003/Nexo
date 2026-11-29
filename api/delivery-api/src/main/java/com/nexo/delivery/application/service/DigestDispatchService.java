package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.domain.entity.Delivery;
import com.nexo.delivery.domain.entity.EmailRequest;
import com.nexo.delivery.domain.entity.enums.EmailRequestStatus;
import com.nexo.delivery.infrastructure.messaging.NotificationCommandPublisher;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import com.nexo.delivery.infrastructure.repository.EmailRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
@Slf4j
@Service
@RequiredArgsConstructor
public class DigestDispatchService {

    private final EmailRequestRepository requestRepository;
    private final DeliveryRepository deliveryRepository;
    private final DeliveryBriefService briefService;
    private final NotificationCommandPublisher notificationPublisher;
    private final DigestComposer composer;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationProperties properties;

    public void queue(UUID userId, LocalDate date, boolean onDemand) {
        transactionTemplate.executeWithoutResult(status -> {
            if (!requestRepository.existsByUserIdAndDeliveryDateAndOnDemandAndStatus(userId, date, onDemand,
                    EmailRequestStatus.PENDING)) {
                requestRepository.save(EmailRequest.of(userId, date, onDemand));
            }
        });
    }

    @Scheduled(initialDelayString = "PT20S", fixedDelayString = "PT20S")
    @SchedulerLock(name = "delivery-digest-dispatch", lockAtMostFor = "PT5M")
    public void dispatch() {
        List<EmailRequest> pending = requestRepository.findByStatusOrderByRequestedAt(EmailRequestStatus.PENDING,
                PageRequest.of(0, properties.digest().perRun()));
        for (EmailRequest request : pending) {
            try {
                dispatch(request.getId());
            } catch (RuntimeException e) {
                log.warn("Digest email {} not sent yet: {}", request.getId(), e.getMessage());
            }
        }
    }

    void dispatch(UUID requestId) {
        EmailRequest request = requestRepository.findById(requestId).orElse(null);
        if (request == null || !request.isPending()) {
            return;
        }
        Selection selection = select(request);
        if (selection.full().isEmpty()) {
            transactionTemplate.executeWithoutResult(status -> requestRepository.findById(requestId)
                    .ifPresent(EmailRequest::empty));
            return;
        }
        List<UUID> missing = selection.full().stream().filter(d -> !d.isBriefReady()).map(Delivery::getContentId)
                .distinct().toList();
        if (!missing.isEmpty()) {
            briefService.request(missing);
            selection = select(request);
        }
        boolean allReady = selection.full().stream().allMatch(Delivery::isBriefReady);
        boolean waitedEnough = request.getRequestedAt().isBefore(Instant.now().minus(properties.digest().maximumWait()));
        if (!allReady && !waitedEnough) {
            return;
        }
        Selection included = selection;
        List<UUID> ids = new ArrayList<>();
        included.full().forEach(d -> ids.add(d.getId()));
        included.listed().forEach(d -> ids.add(d.getId()));
        transactionTemplate.executeWithoutResult(status -> {
            notificationPublisher.publish(composer.compose(request, included.full(), included.listed()));
            deliveryRepository.markEmailed(ids, Instant.now());
            requestRepository.findById(requestId).ifPresent(r -> r.sent(ids.size()));
        });
        log.info("Digest email sent to {}: {} complete and {} listed items", request.getUserId(),
                included.full().size(), included.listed().size());
    }

    record Selection(List<Delivery> full, List<Delivery> listed) {
    }

    private Selection select(EmailRequest request) {
        List<Delivery> items = request.isOnDemand()
                ? deliveryRepository.findDay(request.getUserId(), request.getDeliveryDate(), null)
                : deliveryRepository.findNotEmailedSince(request.getUserId(),
                        request.getRequestedAt().minus(Duration.ofDays(1)));
        return split(items, properties.digest().fullItems(), properties.digest().listedItems());
    }

    /** Picks the complete items in turns across topics, newest first, so every topic is represented. */
    static Selection split(List<Delivery> items, int fullItems, int listedItems) {
        Map<UUID, Deque<Delivery>> byTopic = new LinkedHashMap<>();
        items.forEach(d -> byTopic.computeIfAbsent(d.getTopicId(), t -> new ArrayDeque<>()).add(d));
        Set<Delivery> chosen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Delivery> full = new ArrayList<>();
        while (full.size() < fullItems && byTopic.values().stream().anyMatch(q -> !q.isEmpty())) {
            for (Deque<Delivery> queue : byTopic.values()) {
                if (full.size() < fullItems && !queue.isEmpty()) {
                    Delivery next = queue.poll();
                    full.add(next);
                    chosen.add(next);
                }
            }
        }
        List<Delivery> listed = items.stream().filter(d -> !chosen.contains(d)).limit(listedItems).toList();
        return new Selection(full, listed);
    }
}
