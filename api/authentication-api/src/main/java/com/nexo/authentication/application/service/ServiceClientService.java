package com.nexo.authentication.application.service;

import com.nexo.authentication.domain.entity.AuditLog;
import com.nexo.authentication.application.security.JsonWebTokenService;
import com.nexo.authentication.domain.dto.response.TokenResponse;
import com.nexo.authentication.domain.entity.ServiceClient;
import com.nexo.authentication.domain.exception.BadRequestException;
import com.nexo.authentication.domain.exception.InvalidCredentialsException;
import com.nexo.authentication.domain.util.AuditActions;
import com.nexo.authentication.infrastructure.observability.AuthenticationMetrics;
import com.nexo.authentication.infrastructure.repository.ServiceClientRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@Slf4j
public class ServiceClientService {

    private final ServiceClientRepository serviceClientRepository;
    private final PasswordEncoder passwordEncoder;
    private final JsonWebTokenService jsonWebTokenService;
    private final AuditService auditService;
    private final AuthenticationMetrics authenticationMetrics;

    private final String timingEqualizationHash;

    public ServiceClientService(ServiceClientRepository serviceClientRepository,
                                PasswordEncoder passwordEncoder,
                                JsonWebTokenService jsonWebTokenService,
                                AuditService auditService,
                                AuthenticationMetrics authenticationMetrics) {
        this.serviceClientRepository = serviceClientRepository;
        this.passwordEncoder = passwordEncoder;
        this.jsonWebTokenService = jsonWebTokenService;
        this.auditService = auditService;
        this.authenticationMetrics = authenticationMetrics;
        this.timingEqualizationHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public TokenResponse issueToken(String grantType, String clientId, String clientSecret) {
        if (!"client_credentials".equals(grantType)) {
            throw new BadRequestException("Unsupported grant_type: only client_credentials is supported");
        }
        ServiceClient client = parseClientId(clientId)
                .flatMap(serviceClientRepository::findById)
                .orElse(null);
        if (client == null) {
            passwordEncoder.matches(String.valueOf(clientSecret), timingEqualizationHash);
            throw new InvalidCredentialsException();
        }
        if (!client.isActive() || !passwordEncoder.matches(clientSecret, client.getSecretHash())) {
            throw new InvalidCredentialsException();
        }

        client.recordUsage();
        String token = jsonWebTokenService.generateServiceToken(client);
        auditService.record(null, "service:" + client.getName(), AuditActions.SERVICE_TOKEN_ISSUED, "ServiceClient",
                client.getId().toString(), AuditLog.Result.SUCCESS, null);
        authenticationMetrics.tokenIssued("service");
        return TokenResponse.bearer(token, jsonWebTokenService.getServiceTokenTtlSeconds(),
                String.join(" ", client.getScopes()));
    }

    private Optional<UUID> parseClientId(String clientId) {
        try {
            return Optional.of(UUID.fromString(clientId));
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
