package com.nexo.content.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.nexo.content.domain.exception.ApiException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Tells an outage apart from a bad document. A collected document must never be dead-lettered because the AI
 * service, the authentication service or the database were down for a while: those failures are retried until
 * the dependency is back, and only documents that can never be processed go to the dead letter topic.
 */
public final class IngestionFailures {

    private IngestionFailures() {
    }

    public static boolean isTransient(Throwable failure) {
        Set<Throwable> seen = new HashSet<>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof JsonProcessingException) {
                return false;
            }
            // Our own exceptions and HTTP answers already say what happened; their causes must not override it.
            if (cause instanceof ApiException api) {
                return isOutage(api.getStatus().value());
            }
            if (cause instanceof HttpServerErrorException server) {
                return isOutage(server.getStatusCode().value());
            }
            if (cause instanceof CallNotPermittedException
                    || cause instanceof ResourceAccessException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException
                    || cause instanceof CannotCreateTransactionException
                    || cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    /** A plain 500 is usually caused by the document itself: it gets the bounded retries, then the dead letter topic. */
    private static boolean isOutage(int status) {
        return status == 502 || status == 503 || status == 504;
    }
}
