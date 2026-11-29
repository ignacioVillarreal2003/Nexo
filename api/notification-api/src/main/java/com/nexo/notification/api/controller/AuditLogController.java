package com.nexo.notification.api.controller;

import com.nexo.notification.application.service.AuditService;
import com.nexo.notification.domain.dto.response.ApiResponse;
import com.nexo.notification.domain.dto.response.AuditLogResponse;
import com.nexo.notification.domain.dto.response.PageResponse;
import com.nexo.notification.domain.entity.AuditLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Audit log", description = "Audit trail of privileged actions")
public class AuditLogController {

    private final AuditService auditService;

    @GetMapping("/audit-log")
    @PreAuthorize("hasAuthority('NOTIFICATION_AUDIT_READ')")
    @Operation(summary = "Search the audit trail of privileged actions")
    public ResponseEntity<ApiResponse<PageResponse<AuditLogResponse>>> auditLog(
            @Parameter(description = "Who performed the action") @RequestParam(required = false) UUID userId,
            @Parameter(description = "Action name") @RequestParam(required = false) String action,
            @Parameter(description = "Resource type the action targeted, e.g. NotificationCategory")
            @RequestParam(required = false) String resourceType,
            @Parameter(description = "Resource the action targeted, e.g. a category code or a user id")
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) AuditLog.Result result,
            @Parameter(description = "Filter by request id, to trace one request across services")
            @RequestParam(required = false) String requestId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @ParameterObject @PageableDefault(size = 50) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok(
                auditService.search(userId, action, resourceType, resourceId, result, requestId, from, to, pageable)));
    }
}
