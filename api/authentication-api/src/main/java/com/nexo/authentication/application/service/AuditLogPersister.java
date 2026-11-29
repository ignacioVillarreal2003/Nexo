package com.nexo.authentication.application.service;

import com.nexo.authentication.domain.entity.AuditLog;
import com.nexo.authentication.infrastructure.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
/**
 * Writes each audit entry in its own transaction, synchronously: it survives a rollback of the operation it
 * describes (a failed login is audited even though the login throws) and is never lost in an in-memory queue.
 */
public class AuditLogPersister {

    private final AuditLogRepository auditLogRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persist(AuditLog entry) {
        try {
            auditLogRepository.save(entry);
        } catch (Exception e) {
            log.error("Failed to persist audit entry action={}", entry.getAction(), e);
        }
    }
}
