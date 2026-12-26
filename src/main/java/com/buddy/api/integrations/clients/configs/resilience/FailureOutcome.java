package com.buddy.api.integrations.clients.configs.resilience;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.commons.exceptions.RetryableExternalIntegrationException;
import com.buddy.api.commons.exceptions.TransientExternalIntegrationException;
import java.util.function.Function;
import org.springframework.http.HttpStatus;

enum FailureOutcome {

    RETRYABLE("Transient failure in external service: ", "integration.transient",
        failure -> new RetryableExternalIntegrationException(
            failure.message(), failure.field(), failure.status(), failure.cause())),
    TRANSIENT("Transient failure in external service: ", "integration.transient",
        failure -> new TransientExternalIntegrationException(
            failure.message(), failure.field(), failure.status(), failure.cause())),
    DEFINITIVE("Error in external service: ", "integration.error",
        failure -> new ExternalIntegrationException(
            failure.message(), failure.field(), failure.status(), failure.cause())),
    UNEXPECTED("Unexpected error while communicating with external service: ",
        "integration.unexpected",
        failure -> new TransientExternalIntegrationException(
            failure.message(), failure.field(), failure.status(), failure.cause()));

    private final String messagePrefix;
    private final String field;
    private final Function<Failure, ExternalIntegrationException> factory;

    FailureOutcome(final String messagePrefix,
                   final String field,
                   final Function<Failure, ExternalIntegrationException> factory) {
        this.messagePrefix = messagePrefix;
        this.field = field;
        this.factory = factory;
    }

    static FailureOutcome forStatus(final HttpStatus status) {
        return status.is5xxServerError() ? TRANSIENT : DEFINITIVE;
    }

    ExternalIntegrationException toException(final String integrationName,
                                             final HttpStatus status,
                                             final Throwable cause) {
        return factory.apply(new Failure(
            messagePrefix + integrationName, field, status, cause));
    }

    private record Failure(String message, String field, HttpStatus status, Throwable cause) {
    }
}
