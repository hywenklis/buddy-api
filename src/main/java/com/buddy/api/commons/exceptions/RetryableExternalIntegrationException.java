package com.buddy.api.commons.exceptions;

import java.io.Serial;
import org.springframework.http.HttpStatus;

public class RetryableExternalIntegrationException extends ExternalIntegrationException {

    @Serial
    private static final long serialVersionUID = 5720394857610293847L;

    public RetryableExternalIntegrationException(final String message,
                                                 final String field,
                                                 final HttpStatus status,
                                                 final Throwable cause) {
        super(message, field, status, cause);
    }
}
