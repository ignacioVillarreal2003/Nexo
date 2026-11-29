package com.nexo.delivery.integration;

import com.nexo.delivery.application.security.AuthenticatedUser;
import com.nexo.delivery.application.security.UserAuthenticationToken;
import com.nexo.delivery.domain.entity.Delivery;
import com.nexo.delivery.domain.entity.enums.DeliveryRelation;
import com.nexo.delivery.infrastructure.client.CollectorServiceClient;
import com.nexo.delivery.infrastructure.client.ContentServiceClient;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient;
import com.nexo.delivery.infrastructure.client.TopicServiceClient;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "nexo.security.jwt.json-web-key-set-uri=http://localhost:1/.well-known/json-web-key-set.json",
        "nexo.authentication-service.client-secret=test-secret",
        "nexo.monitoring.password=test-monitoring",
        "nexo.scheduling.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
})
@AutoConfigureMockMvc
@AutoConfigureObservability
@DisplayName("Delivery API on PostgreSQL")
class DeliveryApiIT {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private DeliveryRepository deliveryRepository;

    @MockitoBean private SubscriptionServiceClient subscriptionClient;
    @MockitoBean private TopicServiceClient topicClient;
    @MockitoBean private ContentServiceClient contentClient;
    @MockitoBean private CollectorServiceClient collectorClient;

    private static RequestPostProcessor as(UUID id, String... permissions) {
        Set<String> granted = Set.of(permissions);
        AuthenticatedUser user = new AuthenticatedUser(id, "ana@test.local", Set.of("USER"), granted, false);
        return authentication(new UserAuthenticationToken(user, null,
                granted.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    private Delivery deliveredToday(UUID userId) {
        return deliveryRepository.save(Delivery.of(userId, UUID.randomUUID(), "Energía", LocalDate.now(ZoneOffset.UTC),
                UUID.randomUUID(), "Plan eléctrico", "Resumen.", "https://medio.example/" + UUID.randomUUID(),
                "El Medio", null, Instant.now(), Instant.now(), DeliveryRelation.NEW, null, null));
    }

    @Test
    @DisplayName("the feed needs a token and every user sees only their own items")
    void feedIsPrivate() throws Exception {
        UUID ana = UUID.randomUUID();
        UUID leo = UUID.randomUUID();
        Delivery anasItem = deliveredToday(ana);

        mockMvc.perform(get("/api/v1/feed")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/feed/" + anasItem.getId()).with(as(ana))).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/feed/" + anasItem.getId()).with(as(leo))).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/feed/" + anasItem.getId() + "/read").with(as(leo)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("administration needs its permission")
    void administrationIsRestricted() throws Exception {
        mockMvc.perform(get("/api/v1/administration/delivery-runs").with(as(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/administration/delivery-runs").with(as(UUID.randomUUID(), "DELIVERY_MANAGE")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("metrics and build information need the monitoring credentials; health stays public")
    void actuatorIsProtected() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/prometheus").with(httpBasic("prometheus", "test-monitoring")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("asking for the day by email again right away is refused")
    void emailingTheDayHasACooldown() throws Exception {
        UUID ana = UUID.randomUUID();
        deliveredToday(ana);

        mockMvc.perform(post("/api/v1/feed/email").with(as(ana))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/feed/email").with(as(ana))).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("an oversized search is a validation error")
    void searchIsBounded() throws Exception {
        mockMvc.perform(get("/api/v1/feed/history").with(as(UUID.randomUUID())).param("search", "x".repeat(201)))
                .andExpect(status().isBadRequest());
    }
}
