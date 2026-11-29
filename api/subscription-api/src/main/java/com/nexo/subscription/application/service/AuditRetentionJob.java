package com.nexo.subscription.application.service;

import com.nexo.subscription.infrastructure.repository.AuditLogRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Audit entries carry personal data, so they are kept only for the retention period. The batches are small and
 * deleting twice is harmless, so replicas need no lock.
 */
@Slf4j
@Component
@EnableScheduling
public class AuditRetentionJob {

    private static final int BATCH_SIZE = 1_000;
    private static final int MAXIMUM_BATCHES = 500;

    private final AuditLogRepository auditLogRepository;
    private final Duration retention;

    public AuditRetentionJob(AuditLogRepository auditLogRepository,
                             @Value("${nexo.audit.retention:365d}") Duration retention) {
        if (retention.compareTo(Duration.ofDays(1)) < 0) {
            throw new IllegalArgumentException("nexo.audit.retention must be at least one day");
        }
        this.auditLogRepository = auditLogRepository;
        this.retention = retention;
    }

    @Scheduled(cron = "0 45 3 * * *")
    public void purgeOldEntries() {
        Instant threshold = Instant.now().minus(retention);
        int removed = 0;
        for (int batch = 0; batch < MAXIMUM_BATCHES; batch++) {
            int affected = auditLogRepository.deleteBatchOfEntriesBefore(threshold, BATCH_SIZE);
            removed += affected;
            if (affected < BATCH_SIZE) {
                break;
            }
        }
        if (removed > 0) {
            log.info("Removed {} audit entries older than {} days", removed, retention.toDays());
        }
    }
}
