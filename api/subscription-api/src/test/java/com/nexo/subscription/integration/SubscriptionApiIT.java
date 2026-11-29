package com.nexo.subscription.integration;

import com.nexo.subscription.application.security.AuthenticatedUser;
import com.nexo.subscription.application.security.UserAuthenticationToken;
import com.nexo.subscription.application.service.SubscriptionService;
import com.nexo.subscription.infrastructure.client.TopicCatalogClient;
import com.nexo.subscription.infrastructure.client.TopicCatalogClient.TopicSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "nexo.security.jwt.json-web-key-set-uri=http://localhost:1/.well-known/json-web-key-set.json",
        "nexo.monitoring.password=test-monitoring",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
})
@AutoConfigureMockMvc
@AutoConfigureObservability
@DisplayName("Subscription API on PostgreSQL")
class SubscriptionApiIT {

    private static final UUID TOPIC = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private SubscriptionService service;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private TopicCatalogClient catalog;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from subscriptions");
        jdbc.update("delete from delivery_settings");
        when(catalog.publishedTopics()).thenReturn(Map.of(TOPIC,
                new TopicSummary(TOPIC, "energia", "Energía", "bolt", "Tecnología")));
    }

    private static RequestPostProcessor as(UUID id, String... permissions) {
        Set<String> granted = Set.of(permissions);
        AuthenticatedUser user = new AuthenticatedUser(id, "ana@test.local", Set.of("USER"), granted, false);
        return authentication(new UserAuthenticationToken(user, null,
                granted.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    private void follow(UUID user) throws Exception {
        mockMvc.perform(post("/api/v1/subscriptions").with(as(user))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"topicId\":\"" + TOPIC + "\"}"))
                .andExpect(status().isCreated());
    }

    private void save(UUID user, String zone, int hour, int expected) throws Exception {
        mockMvc.perform(put("/api/v1/delivery-settings").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\":\"" + zone + "\",\"deliveryHour\":" + hour + ",\"paused\":false}"))
                .andExpect(status().is(expected));
    }

    @Test
    @DisplayName("each user only sees their own subscriptions; service endpoints need their permission")
    void accessIsRestricted() throws Exception {
        UUID ana = UUID.randomUUID();
        follow(ana);

        mockMvc.perform(get("/api/v1/subscriptions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/subscriptions").with(as(UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(get("/api/v1/delivery-plans/" + ana).with(as(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/delivery-plans/" + ana)
                        .with(as(UUID.randomUUID(), "SUBSCRIPTION_READ_UNRESTRICTED")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("following twice keeps one active subscription, and unfollowing then following reactivates it")
    void followingIsIdempotent() throws Exception {
        UUID ana = UUID.randomUUID();
        follow(ana);
        follow(ana);
        mockMvc.perform(delete("/api/v1/subscriptions/" + TOPIC).with(as(ana))).andExpect(status().isOk());
        follow(ana);

        assertThat(jdbc.queryForObject("select count(*) from subscriptions where user_id = ? and status = 'ACTIVE'",
                Integer.class, ana)).isEqualTo(1);
        mockMvc.perform(put("/api/v1/delivery-settings").with(as(ana)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timezone\":\"UTC\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("offsets are not accepted as a time zone")
    void offsetsAreRefused() throws Exception {
        UUID ana = UUID.randomUUID();
        save(ana, "+0530", 7, 400);
        save(ana, "GMT+03:00", 7, 400);
        save(ana, "America/Montevideo", 7, 200);
        save(ana, "UTC", 7, 200);
    }

    @Test
    @DisplayName("an unreadable stored zone only affects its owner, never everybody's email")
    void aBadStoredZoneDoesNotStopTheOthers() throws Exception {
        UUID ana = UUID.randomUUID();
        UUID broken = UUID.randomUUID();
        follow(ana);
        follow(broken);
        save(ana, "America/Montevideo", 9, 200);
        jdbc.update("insert into delivery_settings (user_id, timezone, delivery_hour, paused) values (?, '+0530', 3, false)",
                broken);

        List<UUID> due = service.usersDueAt(Instant.parse("2026-11-29T12:00:00Z"));

        assertThat(due).containsExactly(ana);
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
    @DisplayName("the followed topics are still listed while the catalog is down")
    void listingSurvivesACatalogOutage() throws Exception {
        UUID ana = UUID.randomUUID();
        follow(ana);
        when(catalog.publishedTopics()).thenThrow(new IllegalStateException("topic service down"));

        mockMvc.perform(get("/api/v1/subscriptions").with(as(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].topicId").value(TOPIC.toString()));
    }
}
