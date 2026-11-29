package com.nexo.delivery.domain.config;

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
        @Valid @NotNull UserEvents userEvents,
        @Valid @NotNull AuthenticationService authenticationService,
        @Valid @NotNull Downstream subscriptionService,
        @Valid @NotNull Downstream topicService,
        @Valid @NotNull Downstream contentService,
        @Valid @NotNull CollectorService collectorService,
        @Valid @NotNull Events events,
        @Valid @NotNull Selection selection,
        @Valid @NotNull Digest digest,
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

    public record UserEvents(@NotBlank String topic, @NotBlank String deadLetterTopic, @Min(1) int replicas,
                             @Min(1) int concurrency) {
    }

    public record AuthenticationService(@NotBlank String baseUrl, @NotBlank String clientId,
                                        @NotBlank String clientSecret, @NotNull Duration timeout) {
    }

    public record CollectorService(@NotBlank String baseUrl, @NotNull Duration timeout, boolean onDemand,
                                   @NotNull Duration requestCooldown) {
    }

    public record Downstream(@NotBlank String baseUrl, @NotNull Duration timeout) {
    }

    public record Events(@NotBlank String notificationCommandsTopic, @NotNull Duration relayInterval,
                         @Min(1) int relayBatchSize, @Min(1) int relayMaxAttempts) {
    }

    public record Selection(
            @DecimalMin("0.0") @DecimalMax("1.0") double userSimilarityThreshold,
            @NotNull Duration historyWindow,
            @Min(1) int workers,
            @NotBlank String schedule) {
    }

    public record Digest(@NotBlank String schedule, @Min(1) int fullItems, @Min(0) int listedItems,
                         @NotNull Duration maximumWait, @Min(200) int detailedSummaryChars, @Min(1) int perRun,
                         @NotNull Duration onDemandCooldown, @NotNull Duration refreshCooldown) {
    }

    public record Briefs(@NotNull Duration window, @Min(1) int batchSize) {
    }

    public record Monitoring(@NotBlank String username, @NotBlank String password) {
    }
}
