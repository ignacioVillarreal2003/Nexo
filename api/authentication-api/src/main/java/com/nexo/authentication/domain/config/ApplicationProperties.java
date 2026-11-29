package com.nexo.authentication.domain.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.Map;

@ConfigurationProperties(prefix = "nexo")
@Validated
public record ApplicationProperties(
        @Valid @NotNull Security security,
        @Valid @NotNull Notifications notifications,
        @Valid @NotNull Monitoring monitoring,
        @Valid @NotNull Admin admin,
        @Valid @NotNull Events events,
        @Valid @NotNull Map<String, ServiceClient> serviceClients) {

    public record Security(
            @Valid @NotNull JsonWebToken jwt,
            @Valid @NotNull Cors cors,
            @Valid @NotNull Password password,
            @Valid @NotNull Lockout lockout,
            boolean requireEmailVerification,
            @NotNull Duration passwordResetTokenTtl,
            @NotNull Duration emailVerificationTokenTtl,
            @Valid @NotNull RateLimit rateLimit,
            boolean revocationFailClosed) {

        public record JsonWebToken(
                String privateKey,
                @NotBlank String issuer,
                @NotNull Duration accessTokenTtl,
                @NotNull Duration refreshTokenTtl,
                @NotNull Duration refreshTokenRememberMeTtl,
                @NotNull Duration serviceTokenTtl,
                boolean allowEphemeralKey,
                List<String> previousPublicKeys) {

            public List<String> previousPublicKeys() {
                return previousPublicKeys == null ? List.of()
                        : previousPublicKeys.stream().filter(key -> key != null && !key.isBlank()).toList();
            }
        }

        public record Cors(
                @NotNull List<String> allowedOrigins,
                @NotNull List<String> allowedMethods,
                @NotNull List<String> allowedHeaders,
                @NotNull List<String> exposedHeaders,
                boolean allowCredentials,
                long maxAge) {
        }

        public record Password(int bcryptStrength, int historyCount) {
        }

        public record Lockout(
                int maxAttempts,
                @NotNull Duration lockDuration,
                @NotNull Duration attemptWindow) {
        }

        public record RateLimit(
                boolean enabled,
                int authenticationRequests,
                @NotNull Duration authenticationWindow,
                int generalRequests,
                @NotNull Duration generalWindow) {
        }
    }


    public record Notifications(
            boolean enabled,
            @NotBlank String commandsTopic,
            @NotNull Duration relayInterval,
            int relayBatchSize,
            @Min(1) int relayMaxAttempts) {
    }

    public record Monitoring(
            @NotBlank String username,
            @NotBlank String password) {
    }

    public record Admin(
            boolean seedEnabled,
            @NotBlank String email,
            String password,
            @NotBlank String firstName,
            @NotBlank String lastName) {
    }

    /** A machine client (another NEXO service) that obtains tokens with the client_credentials grant. */
    public record ServiceClient(
            @NotNull UUID id,
            @NotBlank String name,
            String description,
            @NotBlank String secret,
            @NotEmpty List<String> scopes) {
    }

    public record Events(
            boolean enabled,
            @NotBlank String userTopic,
            @NotNull Duration relayInterval,
            int relayBatchSize,
            @Min(1) int relayMaxAttempts,
            int partitions,
            int replicas) {
    }
}
