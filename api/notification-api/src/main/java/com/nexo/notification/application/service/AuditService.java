package com.nexo.notification.application.service;

import com.nexo.notification.domain.exception.BadRequestException;
import com.nexo.notification.domain.util.RequestContext;
import com.nexo.notification.application.mapper.AuditLogMapper;
import com.nexo.notification.domain.dto.response.AuditLogResponse;
import com.nexo.notification.domain.dto.response.PageResponse;
import com.nexo.notification.domain.entity.AuditLog;
import com.nexo.notification.infrastructure.repository.AuditLogRepository;
import com.nexo.notification.infrastructure.repository.specification.AuditLogSpecifications;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private static final java.util.Set<String> SORTABLE =
            java.util.Set.of("createdAt", "action", "resourceType", "userId", "result");

    public static final String READ_OTHER_INBOX = "READ_OTHER_INBOX";
    public static final String READ_OTHER_PREFERENCES = "READ_OTHER_PREFERENCES";
    public static final String UPDATE_OTHER_PREFERENCES = "UPDATE_OTHER_PREFERENCES";

    public static final String RESOURCE_TYPE_USER = "User";

    private final AuditLogRepository auditLogRepository;
    private final AuditLogMapper auditLogEntryMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID userId, String userEmail, String action, String resourceType, String resourceId,
                       AuditLog.Result result, Map<String, Object> details) {
        try {
            auditLogRepository.save(AuditLog.of(userId, userEmail, action, resourceType, resourceId,
                    result,
                    MDC.get(RequestContext.CLIENT_IP_MDC_KEY),
                    MDC.get(RequestContext.USER_AGENT_MDC_KEY),
                    MDC.get(RequestContext.REQUEST_ID_MDC_KEY),
                    details == null || details.isEmpty() ? null : details));
        } catch (RuntimeException e) {
            log.error("Could not write the audit entry {} by {} on {}:{}", action, userId, resourceType,
                    resourceId, e);
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(UUID userId, String action, String resourceType,
                                                      String resourceId, AuditLog.Result result,
                                                      String requestId, Instant from, Instant to,
                                                      Pageable pageable) {
        String normalized = action == null || action.isBlank() ? null : action.trim().toUpperCase();
        return PageResponse.from(
                auditLogRepository.findAll(
                        AuditLogSpecifications.search(userId, normalized, resourceType, resourceId, result,
                                requestId, from, to),
                        withDefaultSort(pageable)),
                auditLogEntryMapper::toResponse);
    }

    public static Map<String, Object> details(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            Object value = keysAndValues[i + 1];
            if (value != null) {
                map.put((String) keysAndValues[i], value);
            }
        }
        return map;
    }

    private Pageable withDefaultSort(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new BadRequestException("The audit log cannot be sorted by '%s'; sortable fields are %s"
                        .formatted(order.getProperty(), SORTABLE));
            }
        }
        return pageable.getSort().isSorted()
                ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
