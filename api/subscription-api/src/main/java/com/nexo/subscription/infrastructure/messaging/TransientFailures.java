package com.nexo.subscription.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.nexo.subscription.domain.exception.ApiException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Tells an outage apart from a bad message. A user event must never be dead-lettered because the database or
 * another service was down for a while (a deleted account would keep its data): those failures are retried until
 * the dependency is back, and only messages that can never be processed go to the dead letter topic.
 */
public final class TransientFailures {

    private TransientFailures() {
    }

    public static boolean isTransient(Throwable failure) {
        Set<Throwable> seen = new HashSet<>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof JsonProcessingException) {
                return false;
            }
            if (cause instanceof ApiException api && (api.getStatus() == HttpStatus.SERVICE_UNAVAILABLE
                    || api.getStatus() == HttpStatus.BAD_GATEWAY || api.getStatus() == HttpStatus.GATEWAY_TIMEOUT)) {
                return true;
            }
            if (cause instanceof CallNotPermittedException
                    || cause instanceof ResourceAccessException
                    || cause instanceof HttpServerErrorException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException
                    || cause instanceof CannotCreateTransactionException
                    || cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }
}
