package com.nexo.authentication.integration;

import com.nexo.authentication.domain.entity.ServiceClient;
import com.nexo.authentication.infrastructure.repository.ServiceClientRepository;
import com.nexo.authentication.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Machine-to-machine authentication (JSON Web Key Set + client_credentials)")
class ServiceAuthenticationIT extends AbstractIntegrationTest {

    @Autowired
    private ServiceClientRepository serviceClientRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("the JSON Web Key Set endpoint publishes the RS256 public key without authentication")
    void jsonWebKeySetIsPublic() throws Exception {
        mockMvc.perform(get("/.well-known/json-web-key-set.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
                .andExpect(jsonPath("$.keys[0].use").value("sig"))
                .andExpect(jsonPath("$.keys[0].kid").exists())
                .andExpect(jsonPath("$.keys[0].n").exists())
                .andExpect(jsonPath("$.keys[0].e").exists());
    }

    @Test
    @DisplayName("client_credentials grant issues a scoped token that RBAC honors")
    void clientCredentialsFlow() throws Exception {
        String clientId = registerClient("billing-service", "billing-secret", List.of("USER_READ"));

        MvcResult tokenResult = requestToken(clientId, "billing-secret")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").isNumber())
                .andExpect(jsonPath("$.scope").value("USER_READ"))
                .andReturn();
        String serviceToken = objectMapper.readTree(tokenResult.getResponse().getContentAsString())
                .path("access_token").asText();
        assertThat(serviceToken).isNotBlank();

        mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "firstName", "X", "lastName", "Y",
                                "email", "x@test.local", "password", PASSWORD))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("wrong client secrets, unknown clients and unknown grants are rejected")
    void invalidClientCredentialsRejected() throws Exception {
        String clientId = registerClient("reporting-service", "reporting-secret", List.of("USER_READ"));

        requestToken(clientId, "wrong-secret").andExpect(status().isUnauthorized());
        requestToken(UUID.randomUUID().toString(), "reporting-secret").andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/authentication/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "password")
                        .param("client_id", clientId)
                        .param("client_secret", "reporting-secret"))
                .andExpect(status().isBadRequest());
    }

    private String registerClient(String name, String secret, List<String> scopes) {
        return serviceClientRepository.save(ServiceClient.create(name, passwordEncoder.encode(secret), scopes))
                .getId().toString();
    }

    private ResultActions requestToken(String clientId, String clientSecret) throws Exception {
        return mockMvc.perform(post("/api/v1/authentication/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "client_credentials")
                .param("client_id", clientId)
                .param("client_secret", clientSecret));
    }
}
