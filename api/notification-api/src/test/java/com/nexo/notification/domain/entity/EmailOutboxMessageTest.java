package com.nexo.notification.domain.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Email outbox")
class EmailOutboxMessageTest {

    private static EmailOutboxMessage message() {
        return EmailOutboxMessage.create(UUID.randomUUID(), "AUTHENTICATION_SECURITY", "ana@example.com",
                "Reset your password", "<a href=\"https://app/reset?token=secret\">reset</a>", null, Instant.now());
    }

    @Test
    @DisplayName("the wait doubles after each attempt and never exceeds an hour")
    void backOffDoublesUpToAnHour() {
        EmailOutboxMessage message = message();
        message.claimAttempt(Duration.ofMinutes(1));
        assertThat(Duration.between(Instant.now(), message.getNextAttemptAt())).isLessThanOrEqualTo(Duration.ofMinutes(1));
        message.claimAttempt(Duration.ofMinutes(1));
        assertThat(Duration.between(Instant.now(), message.getNextAttemptAt()))
                .isBetween(Duration.ofSeconds(110), Duration.ofMinutes(2));
        for (int i = 0; i < 12; i++) {
            message.claimAttempt(Duration.ofMinutes(1));
        }
        assertThat(Duration.between(Instant.now(), message.getNextAttemptAt()))
                .isBetween(Duration.ofMinutes(59), Duration.ofHours(1));
    }

    @Test
    @DisplayName("a discarded email keeps no copy of its body, which may carry a single-use link")
    void discardingDropsTheBody() {
        EmailOutboxMessage message = message();
        message.discard("mailbox unavailable", "[discarded]");
        assertThat(message.getBody()).isEqualTo("[discarded]").doesNotContain("token=");
        assertThat(message.getPublishedAt()).isNotNull();
    }
}
