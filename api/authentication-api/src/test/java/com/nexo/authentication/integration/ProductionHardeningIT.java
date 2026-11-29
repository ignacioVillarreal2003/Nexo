package com.nexo.authentication.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexo.authentication.domain.entity.User;
import com.nexo.authentication.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Production hardening")
class ProductionHardeningIT extends AbstractIntegrationTest {

    private ResultActions me(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/v1/authentication/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    @Test
    @DisplayName("revoking another session invalidates its access token immediately, not after it expires")
    void revokingASessionKillsItsAccessToken() throws Exception {
        String email = "two-devices@test.local";
        JsonNode laptop = registerVerifyAndLogin(email);
        JsonNode phone = login(email, PASSWORD);
        String laptopToken = laptop.path("accessToken").asText();
        String phoneToken = phone.path("accessToken").asText();
        me(phoneToken).andExpect(status().isOk());

        JsonNode sessions = objectMapper.readTree(mockMvc.perform(get("/api/v1/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + laptopToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data").path("content");
        String phoneSession = null;
        for (JsonNode session : sessions) {
            if (!session.path("current").asBoolean()) {
                phoneSession = session.path("id").asText();
            }
        }
        assertThat(phoneSession).isNotNull();

        mockMvc.perform(delete("/api/v1/sessions/" + phoneSession)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + laptopToken))
                .andExpect(status().isOk());

        me(phoneToken).andExpect(status().isUnauthorized());
        me(laptopToken).andExpect(status().isOk());
    }

    @Test
    @DisplayName("logging out everywhere invalidates the access tokens of every session at once")
    void logoutAllKillsEveryAccessToken() throws Exception {
        String email = "everywhere@test.local";
        String first = registerVerifyAndLogin(email).path("accessToken").asText();
        String second = login(email, PASSWORD).path("accessToken").asText();

        mockMvc.perform(post("/api/v1/authentication/logout-all")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + first))
                .andExpect(status().isOk());

        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a user cannot change their own email, which would let them claim any mailbox")
    void usersCannotChangeTheirOwnEmail() throws Exception {
        JsonNode session = registerVerifyAndLogin("owner@test.local");
        String id = session.path("user").path("id").asText();

        mockMvc.perform(patch("/api/v1/users/" + id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + session.path("accessToken").asText())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "victim@gmail.com"))))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findByEmailIgnoreCase("owner@test.local")).isPresent();
        assertThat(userRepository.findByEmailIgnoreCase("victim@gmail.com")).isEmpty();
    }

    @Test
    @DisplayName("an email changed by an administrator has to be verified again at the new address")
    void anAdministratorEmailChangeRequiresVerification() throws Exception {
        String admin = loginAsAdmin("email-admin@test.local");
        JsonNode target = registerVerifyAndLogin("before-change@test.local");
        String id = target.path("user").path("id").asText();

        mockMvc.perform(patch("/api/v1/users/" + id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "after-change@test.local"))))
                .andExpect(status().isOk());

        User changed = userRepository.findByEmailIgnoreCase("after-change@test.local").orElseThrow();
        assertThat(changed.isEmailVerified()).isFalse();
        verify(emailService, atLeastOnce()).sendVerificationEmail(
                org.mockito.ArgumentMatchers.argThat(u -> "after-change@test.local".equals(u.getEmail())), anyString());
    }

    @Test
    @DisplayName("parallel wrong passwords still lock the account: no failed attempt is lost")
    void concurrentFailuresLockTheAccount() throws Exception {
        String email = "parallel@test.local";
        register(email);
        verifyEmail(capturedVerificationToken());
        String body = objectMapper.writeValueAsString(Map.of("email", email, "password", "Wrong!Pass1"));

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> attempts = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                attempts.add(() -> mockMvc.perform(post("/api/v1/authentication/login")
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andReturn().getResponse().getStatus());
            }
            for (Future<Integer> attempt : pool.invokeAll(attempts)) {
                assertThat(attempt.get()).isIn(401, 423);
            }
        } finally {
            pool.shutdownNow();
        }

        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(user.isLocked()).isTrue();
    }

    @Test
    @DisplayName("the service clients are provisioned from configuration and only accept the configured secret")
    void serviceClientsComeFromConfiguration() throws Exception {
        mockMvc.perform(post("/api/v1/authentication/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", "c0000000-0000-0000-0000-000000000001")
                        .param("client_secret", "collector-test-secret"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/authentication/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("client_id", "c0000000-0000-0000-0000-000000000001")
                        .param("client_secret", "nexo-collector-dev-secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("the build information is not public")
    void actuatorInfoNeedsMonitoringCredentials() throws Exception {
        mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }
}
