package com.nexo.authentication.integration;

import com.nexo.authentication.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Idempotency-Key handling on POST endpoints")
class IdempotencyIT extends AbstractIntegrationTest {

    private String newUser(String email) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "firstName", "Idem", "lastName", "Potent", "email", email, "password", PASSWORD));
    }

    @Test
    @DisplayName("retrying an authenticated POST with the same key and body replays the first response")
    void retryReplaysFirstResponse() throws Exception {
        String admin = loginAsAdmin("idem-admin-1@test.local");
        String body = newUser("idempotent@test.local");
        long before = userRepository.count();

        MvcResult first = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .header("Idempotency-Key", "create-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        MvcResult second = mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .header("Idempotency-Key", "create-key-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andReturn();

        assertThat(second.getResponse().getContentAsString()).isEqualTo(first.getResponse().getContentAsString());
        assertThat(userRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("the same key with a different body is a different request, not a replay")
    void aDifferentBodyIsNotReplayed() throws Exception {
        String admin = loginAsAdmin("idem-admin-2@test.local");

        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .header("Idempotency-Key", "create-key-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newUser("idempotent-a@test.local")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .header("Idempotency-Key", "create-key-002")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newUser("idempotent-b@test.local")))
                .andExpect(status().isCreated())
                .andExpect(header().doesNotExist("Idempotency-Replayed"));

        assertThat(userRepository.findByEmailIgnoreCase("idempotent-b@test.local")).isPresent();
    }

    @Test
    @DisplayName("a login is never served from the cache: repeating the key with a wrong password gets no tokens")
    void loginResponsesAreNeverReplayed() throws Exception {
        String email = "idem-login@test.local";
        register(email);
        verifyEmail(capturedVerificationToken());

        mockMvc.perform(post("/api/v1/authentication/login")
                        .header("Idempotency-Key", "login-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/authentication/login")
                        .header("Idempotency-Key", "login-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "Wrong!Pass1"))))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Idempotency-Replayed"));
    }
}
