package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.domain.entity.Delivery;
import com.nexo.delivery.infrastructure.client.ContentServiceClient;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryBriefService {

    /** The most ids the content service accepts in one request. */
    private static final int MAXIMUM_IDS_PER_REQUEST = 200;

    private final DeliveryRepository deliveryRepository;
    private final ContentServiceClient contentClient;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationProperties properties;

    public int request(Collection<UUID> contentIds) {
        List<UUID> ids = List.copyOf(contentIds);
        int applied = 0;
        for (int from = 0; from < ids.size(); from += MAXIMUM_IDS_PER_REQUEST) {
            List<ContentServiceClient.ContentBrief> briefs;
            try {
                briefs = contentClient.briefs(ids.subList(from, Math.min(from + MAXIMUM_IDS_PER_REQUEST, ids.size())));
            } catch (RuntimeException e) {
                log.info("Full briefs not requested now, content service unavailable: {}", e.getMessage());
                break;
            }
            applied += apply(briefs);
        }
        return applied;
    }

    private int apply(List<ContentServiceClient.ContentBrief> briefs) {
        if (briefs.isEmpty()) {
            return 0;
        }
        Map<UUID, ContentServiceClient.ContentBrief> byContent = briefs.stream()
                .collect(Collectors.toMap(ContentServiceClient.ContentBrief::id, Function.identity(), (a, b) -> a));
        Integer applied = transactionTemplate.execute(status -> {
            List<Delivery> pending = deliveryRepository.findByContentIdInAndBriefReadyFalse(byContent.keySet());
            for (Delivery delivery : pending) {
                ContentServiceClient.ContentBrief b = byContent.get(delivery.getContentId());
                delivery.applyBrief(b.title(), b.summary(), b.titleEn(), b.summaryEn(), b.detailedSummary(),
                        b.detailedSummaryEn(), b.keyPoints(), b.keyPointsEn(), b.whyItMatters(), b.whyItMattersEn(),
                        b.readingMinutes(), b.imageUrl(), b.originalUrl());
            }
            return pending.size();
        });
        return applied == null ? 0 : applied;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1M")
    @SchedulerLock(name = "delivery-brief-sync", lockAtMostFor = "PT5M")
    public void syncRecent() {
        List<UUID> contentIds = deliveryRepository.findContentIdsWithoutBrief(
                Instant.now().minus(properties.briefs().window()), PageRequest.of(0, properties.briefs().batchSize()));
        int applied = request(contentIds);
        if (applied > 0) {
            log.info("Copied the full brief into {} delivered items", applied);
        }
    }
}
