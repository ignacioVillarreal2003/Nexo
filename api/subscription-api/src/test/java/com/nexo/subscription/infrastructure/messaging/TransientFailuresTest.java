package com.nexo.subscription.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonParseException;
import com.nexo.subscription.domain.exception.ApiException;
import com.nexo.subscription.domain.exception.ErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.ResourceAccessException;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Outage or bad document")
class TransientFailuresTest {

    @Test
    @DisplayName("an unavailable dependency is transient, even wrapped by the listener")
    void outagesAreTransient() {
        ApiException aiDown = new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, "AI down");
        assertThat(TransientFailures.isTransient(new ListenerExecutionFailedException("listener", aiDown))).isTrue();
        assertThat(TransientFailures.isTransient(
                CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("ai")))).isTrue();
        assertThat(TransientFailures.isTransient(new ResourceAccessException("timeout", new ConnectException()))).isTrue();
        assertThat(TransientFailures.isTransient(new CannotCreateTransactionException("database down"))).isTrue();
    }

    @Test
    @DisplayName("a document that can never be processed is not transient")
    void badDocumentsAreNot() {
        assertThat(TransientFailures.isTransient(new JsonParseException(null, "not json"))).isFalse();
        assertThat(TransientFailures.isTransient(new DataIntegrityViolationException("too long"))).isFalse();
        assertThat(TransientFailures.isTransient(new IllegalStateException("bad state"))).isFalse();
        assertThat(TransientFailures.isTransient(new IllegalArgumentException("bad"))).isFalse();
    }
}
