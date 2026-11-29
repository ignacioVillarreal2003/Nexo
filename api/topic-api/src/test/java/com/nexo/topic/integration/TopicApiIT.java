package com.nexo.topic.integration;

import com.nexo.topic.application.security.AuthenticatedUser;
import com.nexo.topic.application.security.UserAuthenticationToken;
import org.junit.jupiter.api.AfterEach;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Redis is deliberately unreachable: the catalog has to keep answering from the database. */
@SpringBootTest(properties = {
        "nexo.security.jwt.json-web-key-set-uri=http://localhost:1/.well-known/json-web-key-set.json",
        "nexo.monitoring.password=test-monitoring",
        "spring.data.redis.port=1",
        "spring.data.redis.timeout=500ms",
})
@AutoConfigureMockMvc
@AutoConfigureObservability
@DisplayName("Topic API on PostgreSQL, with Redis down")
class TopicApiIT {

    private static final String SLUG = "acciones-etfs";

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void restore() {
        jdbc.update("update topics set status = 'ACTIVE' where slug = ?", SLUG);
    }

    private static RequestPostProcessor as(String... permissions) {
        Set<String> granted = Set.of(permissions);
        AuthenticatedUser user = new AuthenticatedUser(UUID.randomUUID(), "ana@test.local", Set.of("USER"), granted, false);
        return authentication(new UserAuthenticationToken(user, null,
                granted.stream().map(SimpleGrantedAuthority::new).collect(Collectors.toSet())));
    }

    @Test
    @DisplayName("the public catalog answers from the database when the cache is unavailable")
    void catalogSurvivesARedisOutage() throws Exception {
        mockMvc.perform(get("/api/v1/categories")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].topics").isArray());
        mockMvc.perform(get("/api/v1/topics/" + SLUG)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("a deactivated topic and its sources disappear for anonymous callers")
    void hiddenTopicsAreNotPublic() throws Exception {
        jdbc.update("update topics set status = 'INACTIVE' where slug = ?", SLUG);
        String id = jdbc.queryForObject("select id::text from topics where slug = ?", String.class, SLUG);

        mockMvc.perform(get("/api/v1/topics/" + SLUG)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/topics/" + id)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/topics/" + SLUG + "/sources")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/administration/topics/" + id).with(as("TOPIC_MANAGE")))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("administration and the collection plan need their permissions")
    void managementIsRestricted() throws Exception {
        mockMvc.perform(get("/api/v1/administration/topics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/administration/topics").with(as())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/collection-plan").with(as("TOPIC_MANAGE"))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/collection-plan").with(as("TOPIC_PLAN_READ"))).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/administration/sources").with(as("TOPIC_MANAGE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"type\":\"RSS\",\"url\":\"file:///etc/passwd\",\"maxItems\":5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("editing a topic keeps the fields the editor does not send, and long names still save")
    void editingKeepsWhatIsNotSent() throws Exception {
        String id = jdbc.queryForObject("select id::text from topics where slug = 'pais-argentina'", String.class);
        String category = jdbc.queryForObject("select category_id::text from topics where id = ?::uuid",
                String.class, id);
        jdbc.update("update topics set image_url = 'https://img.example/ar.png' where id = ?::uuid", id);

        mockMvc.perform(put("/api/v1/administration/topics/" + id).with(as("TOPIC_MANAGE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"" + category + "\",\"name\":\"Argentina\",\"slug\":\"pais-argentina\","
                                + "\"description\":\"Lo más importante\",\"keywords\":[\"Argentina\"]}"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select country_code from topics where id = ?::uuid", String.class, id))
                .isEqualTo("AR");
        assertThat(jdbc.queryForObject("select image_url from topics where id = ?::uuid", String.class, id))
                .isEqualTo("https://img.example/ar.png");

        mockMvc.perform(post("/api/v1/administration/topics").with(as("TOPIC_MANAGE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"" + category + "\",\"name\":\"" + "Tema largo ".repeat(10).trim() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.topic.slug").value(org.hamcrest.Matchers.hasLength(80)));
        mockMvc.perform(post("/api/v1/administration/topics").with(as("TOPIC_MANAGE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"" + category + "\",\"name\":\"x\",\"sourceIds\":[null]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("the public search is bounded")
    void searchIsBounded() throws Exception {
        mockMvc.perform(get("/api/v1/topics").param("search", "x".repeat(101))).andExpect(status().isBadRequest());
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
}
