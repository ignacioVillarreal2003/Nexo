package com.nexo.content.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.content.application.security.AuthenticatedUser;
import com.nexo.content.application.security.UserAuthenticationToken;
import com.nexo.content.application.service.ContentIngestionService;
import com.nexo.content.domain.entity.Content;
import com.nexo.content.domain.entity.enums.BriefStatus;
import com.nexo.content.domain.entity.enums.ContentStatus;
import com.nexo.content.infrastructure.client.AiServiceClient;
import com.nexo.content.infrastructure.messaging.ContentCollectedEvent;
import com.nexo.content.infrastructure.repository.ContentRepository;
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
import org.testcontainers.utility.DockerImageName;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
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
@DisplayName("Content API on PostgreSQL")
class ContentApiIT {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    static {
        POSTGRES.start();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ContentIngestionService ingestionService;
    @Autowired private ContentRepository contentRepository;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private AiServiceClient aiServiceClient;

    private static RequestPostProcessor as(boolean service, String... authorities) {
        Set<String> granted = Set.of(authorities);
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), service ? null : "ana@test.local",
                service ? Set.of("SERVICE") : Set.of("USER"), granted, service);
        return authentication(new UserAuthenticationToken(user, null,
                granted.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    private static ContentCollectedEvent event(String url) {
        return event(url, "Texto de la nota sobre energía.");
    }

    private static ContentCollectedEvent event(String url, String text) {
        return new ContentCollectedEvent(null, UUID.randomUUID(), "Energía", null, List.of("energía"), 0.5,
                UUID.randomUUID(), "El Medio", url, "Plan eléctrico", text, null, null,
                null, "es");
    }

    private static AiServiceClient.Analysis relevant() {
        float[] embedding = new float[384];
        Arrays.fill(embedding, 0.05f);
        embedding[(int) (Math.random() * 384)] = 1f;
        return new AiServiceClient.Analysis(true, 0.9, 0.8, "Plan eléctrico", "Resumen.", "Power plan", "Summary.",
                List.of("energía"), List.of(), "es", "GEMINI", "central", embedding);
    }

    // ------------------------------------------------------------------ security

    @Test
    @DisplayName("every API endpoint needs a token")
    void anonymousCallsAreRejected() throws Exception {
        mockMvc.perform(get("/api/v1/administration/contents")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/contents/candidates").param("topicId", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/topics/" + UUID.randomUUID() + "/content-summary"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("each endpoint demands its own permission")
    void permissionsAreEnforced() throws Exception {
        mockMvc.perform(get("/api/v1/administration/contents").with(as(false)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/administration/contents").with(as(false, "CONTENT_REVIEW")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/pipeline-runs").with(as(false, "CONTENT_REVIEW"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trigger\":\"MANUAL\",\"topicsPlanned\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/pipeline-runs").with(as(true, "CONTENT_INGEST"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trigger\":\"MANUAL\",\"topicsPlanned\":1}"))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/topics/" + UUID.randomUUID() + "/content-summary").with(as(false)))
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
    @DisplayName("oversized inputs are a validation error, not a database error")
    void inputsAreBounded() throws Exception {
        mockMvc.perform(get("/api/v1/administration/contents").with(as(false, "CONTENT_REVIEW"))
                        .param("search", "x".repeat(201)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/pipeline-errors").with(as(true, "CONTENT_INGEST"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("stage", "FETCH", "message", "m".repeat(4001)))))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ ingestion

    @Test
    @DisplayName("a relevant document is published and its full brief is queued right away")
    void ingestionPublishesAndQueuesTheBrief() {
        when(aiServiceClient.analyze(any())).thenReturn(relevant());
        String url = "https://medio.example/nota-" + UUID.randomUUID();

        ingestionService.ingest(event(url));

        Content stored = contentRepository.findAll().stream()
                .filter(c -> c.getOriginalUrl().equals(url)).findFirst().orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ContentStatus.PUBLISHED);
        assertThat(stored.getBriefStatus()).isEqualTo(BriefStatus.PENDING);
    }

    @Test
    @DisplayName("a document rejected for one topic is published for another where it is relevant")
    void aRejectedDocumentCanBePublishedForAnotherTopic() {
        AiServiceClient.Analysis relevant = relevant();
        AiServiceClient.Analysis offTopic = new AiServiceClient.Analysis(false, 0.1, 0.8, "Plan", "Resumen.", "Plan",
                "Summary.", List.of(), List.of(), "es", "GEMINI", "off topic", relevant.embedding());
        when(aiServiceClient.analyze(any())).thenReturn(offTopic, relevant);
        String url = "https://medio.example/nota-" + UUID.randomUUID();
        // Different text per run, so it is not taken for a textual copy of another test's document.
        String text = "Nota " + UUID.randomUUID() + " " + UUID.randomUUID();
        ContentCollectedEvent first = event(url, text);
        ContentCollectedEvent second = event(url, text);

        ingestionService.ingest(first);
        ingestionService.ingest(second);

        UUID id = contentRepository.findAll().stream()
                .filter(c -> c.getOriginalUrl().equals(url)).findFirst().orElseThrow().getId();
        assertThat(jdbc.queryForObject("select status from contents where id = ?", String.class, id))
                .isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForList("select topic_id from content_topics where content_id = ?", UUID.class, id))
                .containsExactly(second.topicId());
    }

    @Test
    @DisplayName("a URL longer than the table allows is recorded as failed instead of breaking the consumer")
    void tooLongUrlsAreNotStored() {
        long before = contentRepository.count();
        String url = "https://medio.example/" + "a".repeat(ContentCollectedEvent.MAXIMUM_URL_LENGTH);

        ingestionService.ingest(event(url));

        assertThat(contentRepository.count()).isEqualTo(before);
    }
}
