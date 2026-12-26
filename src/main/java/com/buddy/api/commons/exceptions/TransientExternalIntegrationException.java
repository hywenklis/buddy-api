package com.buddy.api.commons.exceptions;

import java.io.Serial;
import org.springframework.http.HttpStatus;

public class TransientExternalIntegrationException extends ExternalIntegrationException {

    @Serial
    private static final long serialVersionUID = 6831205968721304958L;

    public TransientExternalIntegrationException(final String message,
                                                 final String field,
                                                 final HttpStatus status,
                                                 final Throwable cause) {
        super(message, field, status, cause);
    }
}
