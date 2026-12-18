package com.buddy.api.commons.exceptions;

import java.io.Serial;
import org.springframework.http.HttpStatus;

public class ExternalIntegrationException extends DomainException {

    @Serial
    private static final long serialVersionUID = 4819203847561029384L;

    public ExternalIntegrationException(final String message,
                                        final String field,
                                        final HttpStatus status,
                                        final Throwable cause) {
        super(message, field, status, cause);
    }
}
