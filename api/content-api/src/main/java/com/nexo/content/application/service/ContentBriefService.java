package com.nexo.content.application.service;

import com.nexo.content.domain.dto.response.ContentBriefResponse;
import com.nexo.content.domain.config.ApplicationProperties;
import com.nexo.content.domain.entity.Content;
import com.nexo.content.domain.entity.enums.AiMode;
import com.nexo.content.domain.entity.enums.BriefStatus;
import com.nexo.content.domain.exception.AiRejectedException;
import com.nexo.content.infrastructure.client.AiServiceClient;
import com.nexo.content.infrastructure.repository.ContentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContentBriefService {

    /** Two in a row means the AI is down: the rest of the queue waits for the next run. */
    private static final int MAXIMUM_FAILURES_IN_A_ROW = 2;

    private final ContentRepository contentRepository;
    private final AiServiceClient aiServiceClient;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationProperties properties;

    public List<ContentBriefResponse> request(Collection<UUID> ids) {
        List<ContentBriefResponse> ready = transactionTemplate.execute(status -> {
            List<Content> contents = contentRepository.findAllById(ids);
            long queued = contents.stream().filter(Content::requestBrief).count();
            if (queued > 0) {
                log.info("Queued the full brief of {} contents", queued);
            }
            return contents.stream().filter(Content::hasBrief).map(ContentBriefService::toResponse).toList();
        });
        return ready == null ? List.of() : ready;
    }

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT20S")
    @SchedulerLock(name = "content-brief-writer", lockAtMostFor = "PT15M")
    public void writePending() {
        List<UUID> pending = contentRepository.findIdsByBriefStatus(BriefStatus.PENDING,
                PageRequest.of(0, properties.briefs().perRun()));
        int written = 0;
        int failuresInARow = 0;
        for (UUID id : pending) {
            if (write(id)) {
                written++;
                failuresInARow = 0;
            } else if (++failuresInARow >= MAXIMUM_FAILURES_IN_A_ROW) {
                break;
            }
        }
        if (written > 0) {
            log.info("Wrote the full brief of {} contents", written);
        }
    }

    boolean write(UUID id) {
        Content content = contentRepository.findById(id).orElse(null);
        if (content == null || !content.isBriefPending()) {
            return true;
        }
        boolean allowFallback = content.getBriefRequestedAt() != null
                && content.getBriefRequestedAt().isBefore(Instant.now().minus(properties.briefs().fallbackAfter()));
        int maximumAttempts = properties.briefs().maximumAttempts();
        String text = content.getBodyText() != null ? content.getBodyText() : content.getBodyExcerpt();
        AiServiceClient.BriefResult result;
        try {
            result = aiServiceClient.brief(new AiServiceClient.BriefRequest(content.getOriginalTitle(),
                    text == null ? "" : text, content.getOriginalUrl(), content.getSourceName(),
                    null, content.getPublicationDate() == null ? null
                    : content.getPublicationDate().withOffsetSameInstant(ZoneOffset.UTC), allowFallback));
        } catch (AiRejectedException e) {
            log.warn("The AI could not write the brief of {}: {}", id, e.getMessage());
            transactionTemplate.executeWithoutResult(status -> contentRepository.findById(id)
                    .ifPresent(c -> c.briefAttemptFailed(maximumAttempts)));
            return false;
        } catch (RuntimeException e) {
            // An outage never gives up on a brief; counting it only moves this one behind the others.
            log.info("Brief of {} postponed, the AI is not available: {}", id, e.getMessage());
            transactionTemplate.executeWithoutResult(status -> contentRepository.findById(id)
                    .ifPresent(c -> c.briefAttemptFailed(Integer.MAX_VALUE)));
            return false;
        }
        if (result.detailedSummary() == null || result.detailedSummary().isBlank()) {
            transactionTemplate.executeWithoutResult(status -> contentRepository.findById(id)
                    .ifPresent(c -> c.briefAttemptFailed(maximumAttempts)));
            return true;
        }
        transactionTemplate.executeWithoutResult(status -> contentRepository.findById(id).ifPresent(c ->
                c.applyBrief(new Content.Brief(result.title(), result.titleEn(), result.summary(), result.summaryEn(),
                        result.detailedSummary(), result.detailedSummaryEn(), result.keyPoints(), result.keyPointsEn(),
                        result.whyItMatters(), result.whyItMattersEn(), result.readingMinutes(), AiMode.from(result.mode()),
                        result.imageUrl(), result.resolvedUrl()))));
        return true;
    }

    static ContentBriefResponse toResponse(Content c) {
        return new ContentBriefResponse(c.getId(), c.getTitle(), c.getSummary(), c.getTitleEn(), c.getSummaryEn(),
                c.getDetailedSummary(), c.getDetailedSummaryEn(), List.copyOf(c.getKeyPoints()),
                List.copyOf(c.getKeyPointsEn()), c.getWhyItMatters(), c.getWhyItMattersEn(), c.getReadingMinutes(),
                c.getImageUrl(), c.getOriginalUrl());
    }
}
