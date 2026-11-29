package com.nexo.content.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonParseException;
import com.nexo.content.domain.exception.AiRejectedException;
import com.nexo.content.domain.exception.ApiException;
import com.nexo.content.domain.exception.BadRequestException;
import com.nexo.content.domain.exception.ErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Outage or bad document")
class IngestionFailuresTest {

    @Test
    @DisplayName("an unavailable dependency is transient, even wrapped by the listener")
    void outagesAreTransient() {
        ApiException aiDown = new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, "AI down");
        assertThat(IngestionFailures.isTransient(new ListenerExecutionFailedException("listener", aiDown))).isTrue();
        assertThat(IngestionFailures.isTransient(
                CallNotPermittedException.createCallNotPermittedException(CircuitBreaker.ofDefaults("ai")))).isTrue();
        assertThat(IngestionFailures.isTransient(new ResourceAccessException("timeout", new ConnectException()))).isTrue();
        assertThat(IngestionFailures.isTransient(new CannotCreateTransactionException("database down"))).isTrue();
    }

    @Test
    @DisplayName("a document the AI rejects or fails on is not retried for ever")
    void rejectedDocumentsAreNot() {
        HttpServerErrorException broken = HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "boom",
                HttpHeaders.EMPTY, new byte[0], null);
        assertThat(IngestionFailures.isTransient(new AiRejectedException(broken))).isFalse();
        assertThat(IngestionFailures.isTransient(broken)).isFalse();
        assertThat(IngestionFailures.isTransient(HttpServerErrorException.create(HttpStatus.BAD_GATEWAY, "gateway",
                HttpHeaders.EMPTY, new byte[0], null))).isTrue();
    }

    @Test
    @DisplayName("a document that can never be processed is not transient")
    void badDocumentsAreNot() {
        assertThat(IngestionFailures.isTransient(new JsonParseException(null, "not json"))).isFalse();
        assertThat(IngestionFailures.isTransient(new DataIntegrityViolationException("too long"))).isFalse();
        assertThat(IngestionFailures.isTransient(new BadRequestException("invalid"))).isFalse();
        assertThat(IngestionFailures.isTransient(new IllegalArgumentException("bad"))).isFalse();
    }
}
