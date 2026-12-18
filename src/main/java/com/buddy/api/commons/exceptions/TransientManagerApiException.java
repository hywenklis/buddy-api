package com.buddy.api.commons.exceptions;

import java.io.Serial;
import org.springframework.http.HttpStatus;

public class TransientManagerApiException extends ManagerApiException {

    @Serial
    private static final long serialVersionUID = 6182047391827364510L;

    public TransientManagerApiException(final String message,
                                        final String field,
                                        final HttpStatus status,
                                        final Throwable cause
    ) {
        super(message, field, status, cause);
    }
}
