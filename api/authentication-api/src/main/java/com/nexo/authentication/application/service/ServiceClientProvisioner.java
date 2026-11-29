package com.nexo.authentication.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.authentication.domain.config.ApplicationProperties;
import com.nexo.authentication.domain.entity.ServiceClient;
import com.nexo.authentication.infrastructure.repository.ServiceClientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Keeps the machine clients of the other services in line with the configuration: creates the missing ones
 * with their well-known ids, rotates a secret when the configured one no longer matches, syncs scopes and
 * deactivates clients that are no longer configured.
 */
@Component
@Order(0)
@RequiredArgsConstructor
@Slf4j
public class ServiceClientProvisioner implements ApplicationRunner {

    private final ApplicationProperties properties;
    private final ServiceClientRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (ApplicationProperties.ServiceClient config : properties.serviceClients().values()) {
            sync(config);
        }
        Set<UUID> configured = properties.serviceClients().values().stream()
                .map(ApplicationProperties.ServiceClient::id)
                .collect(Collectors.toSet());
        repository.findAll().stream()
                .filter(client -> client.isActive() && !configured.contains(client.getId()))
                .forEach(client -> {
                    client.deactivate();
                    log.warn("Deactivated service client {} because it is no longer configured", client.getName());
                });
    }

    private void sync(ApplicationProperties.ServiceClient config) {
        List<String> scopes = List.copyOf(config.scopes());
        ServiceClient existing = repository.findById(config.id()).orElse(null);
        if (existing == null) {
            jdbcTemplate.update("""
                            INSERT INTO service_clients (id, name, description, secret_hash, scopes, active, created_by)
                            VALUES (?, ?, ?, ?, CAST(? AS jsonb), true, 'system')""",
                    config.id(), config.name(), config.description(), passwordEncoder.encode(config.secret()),
                    json(scopes));
            log.info("Created service client {}", config.name());
            return;
        }
        boolean secretChanged = !passwordEncoder.matches(config.secret(), existing.getSecretHash());
        existing.configure(config.name(), config.description(), scopes,
                secretChanged ? passwordEncoder.encode(config.secret()) : existing.getSecretHash());
        if (secretChanged) {
            log.info("Rotated the secret of service client {}", config.name());
        }
    }

    private String json(List<String> scopes) {
        try {
            return objectMapper.writeValueAsString(scopes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the scopes", e);
        }
    }
}
