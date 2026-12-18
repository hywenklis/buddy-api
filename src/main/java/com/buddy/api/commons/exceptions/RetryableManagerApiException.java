package com.buddy.api.commons.exceptions;

import java.io.Serial;
import org.springframework.http.HttpStatus;

public class RetryableManagerApiException extends ManagerApiException {

    @Serial
    private static final long serialVersionUID = 4172605184937201845L;

    public RetryableManagerApiException(final String message,
                                        final String field,
                                        final HttpStatus status,
                                        final Throwable cause
    ) {
        super(message, field, status, cause);
    }
}
