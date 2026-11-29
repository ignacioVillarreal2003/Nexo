package com.nexo.content.domain.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "nexo")
@Validated
public record ApplicationProperties(
        @Valid @NotNull Security security,
        @Valid @NotNull Collected collected,
        @Valid @NotNull AuthenticationService authenticationService,
        @Valid @NotNull AiService aiService,
        @Valid @NotNull Deduplication deduplication,
        @Valid @NotNull Candidates candidates,
        @Valid @NotNull Runs runs,
        @Valid @NotNull Briefs briefs,
        @Valid @NotNull Monitoring monitoring) {

    public record Security(@Valid @NotNull JsonWebToken jwt, @Valid @NotNull Cors cors) {

        /** Tokens are RS256, signed by the authentication service and verified through its key set. */
        public record JsonWebToken(@NotBlank String jsonWebKeySetUri, @NotBlank String issuer) {
        }

        public record Cors(
                @NotNull List<String> allowedOrigins,
                @NotNull List<String> allowedMethods,
                @NotNull List<String> allowedHeaders,
                @NotNull List<String> exposedHeaders,
                boolean allowCredentials,
                long maxAge) {
        }
    }

    public record Collected(@NotBlank String topic, @NotBlank String deadLetterTopic, @Min(1) int partitions,
                            @Min(1) int replicas, @Min(1) int concurrency) {
    }

    public record AuthenticationService(@NotBlank String baseUrl, @NotBlank String clientId,
                                        @NotBlank String clientSecret, @NotNull Duration timeout) {
    }

    public record AiService(@NotBlank String baseUrl, @NotNull Duration timeout) {
    }

    public record Deduplication(
            @DecimalMin("0.0") @DecimalMax("1.0") double semanticDuplicateThreshold,
            @DecimalMin("0.0") @DecimalMax("1.0") double semanticRelatedThreshold,
            @Min(0) int simhashMaximumDistance,
            @NotNull Duration window,
            @DecimalMin("0.0") @DecimalMax("1.0") double minimumQuality) {
    }

    public record Candidates(@NotNull Duration window) {
    }

    public record Runs(@NotNull Duration staleAfter) {
    }

    public record Briefs(@Min(1) int perRun, @Min(1) int maximumAttempts, @NotNull Duration fallbackAfter) {
    }

    public record Monitoring(@NotBlank String username, @NotBlank String password) {
    }
}
