package com.nexo.delivery.domain.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Outbox retries")
class OutboxEventTest {

    @Test
    @DisplayName("each failure waits longer before the next attempt, up to ten minutes")
    void failuresBackOff() {
        OutboxEvent event = OutboxEvent.forTopic("t", "TYPE", "k", UUID.randomUUID(), "{}", null);

        event.markFailed("broker down");
        Duration first = Duration.between(Instant.now(), event.getNextAttemptAt());
        event.markFailed("broker down");
        Duration second = Duration.between(Instant.now(), event.getNextAttemptAt());
        for (int i = 0; i < 20; i++) {
            event.markFailed("broker down");
        }
        Duration capped = Duration.between(Instant.now(), event.getNextAttemptAt());

        assertThat(first).isBetween(Duration.ofSeconds(4), Duration.ofSeconds(5));
        assertThat(second).isBetween(Duration.ofSeconds(9), Duration.ofSeconds(10));
        assertThat(capped).isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10));
    }

    @Test
    @DisplayName("thirty attempts cover a broker outage of several hours")
    void thirtyAttemptsSpanHours() {
        OutboxEvent event = OutboxEvent.forTopic("t", "TYPE", "k", UUID.randomUUID(), "{}", null);
        Duration total = Duration.ZERO;
        Instant before = Instant.now();
        for (int i = 0; i < 30; i++) {
            event.markFailed("broker down");
            total = total.plus(Duration.between(before, event.getNextAttemptAt()));
        }
        assertThat(total).isGreaterThan(Duration.ofHours(3));
    }
}
