package com.nexo.authentication.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.authentication.domain.entity.User;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import com.nexo.authentication.infrastructure.repository.UserRepository;
import com.nexo.authentication.infrastructure.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "nexo.security.jwt.private-key=",
        "nexo.security.jwt.allow-ephemeral-key=true",
        "nexo.monitoring.password=test-monitoring",
        "nexo.service-clients.collector.secret=collector-test-secret",
        "nexo.service-clients.content.secret=content-test-secret",
        "nexo.service-clients.delivery.secret=delivery-test-secret",
        "nexo.security.rate-limit.enabled=false",
        "nexo.security.require-email-verification=true",
        "nexo.notifications.enabled=false",
        "nexo.events.enabled=false",
        "nexo.google.client-id=test-client",
})
@AutoConfigureMockMvc
@AutoConfigureObservability
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @ServiceConnection(name = "redis")
    @SuppressWarnings("resource")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected RoleRepository roleRepository;

    @Autowired
    protected TransactionTemplate transactionTemplate;

    @MockitoBean
    protected EmailService emailService;

    protected static final String PASSWORD = "S3cure!Password";

    @BeforeEach
    void resetEmailMock() {
        reset(emailService);
    }

    protected void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/authentication/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "firstName", "Jane",
                                "lastName", "Doe",
                                "email", email,
                                "password", PASSWORD))))
                .andExpect(status().isAccepted());
    }

    protected String capturedVerificationToken() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(emailService, atLeastOnce())
                .sendVerificationEmail(org.mockito.ArgumentMatchers.any(), captor.capture());
        return captor.getValue();
    }

    protected void verifyEmail(String rawToken) throws Exception {
        mockMvc.perform(post("/api/v1/authentication/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
                .andExpect(status().isOk());
    }

    protected JsonNode registerVerifyAndLogin(String email) throws Exception {
        register(email);
        verifyEmail(capturedVerificationToken());
        return login(email, PASSWORD);
    }

    protected JsonNode login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/authentication/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    protected String loginAsAdmin(String email) throws Exception {
        register(email);
        verifyEmail(capturedVerificationToken());
        transactionTemplate.executeWithoutResult(tx -> {
            User user = userRepository.findByEmailWithAuthorities(email).orElseThrow();
            user.updateRoles(Set.of(roleRepository.findByName("ADMIN").orElseThrow()));
        });
        return login(email, PASSWORD).path("accessToken").asText();
    }
}
