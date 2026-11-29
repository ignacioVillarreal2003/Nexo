package com.nexo.content.domain.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * The AI service answered, but could not process this document: asking again gives the same result. It is kept
 * apart from an outage, which is retried for as long as it lasts.
 */
public class AiRejectedException extends ApiException {

    public AiRejectedException(Throwable cause) {
        super(ErrorCode.VALIDATION_FAILED, HttpStatus.UNPROCESSABLE_ENTITY,
                "The AI service could not process this content", Map.of(), cause);
    }
}
