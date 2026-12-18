package com.buddy.api.integrations.clients.configs.resilience;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ExternalIntegrationFallback {

    public RuntimeException handle(final String integrationName, final Throwable throwable) {
        return switch (throwable) {
            case CallNotPermittedException ignored -> circuitOpen(integrationName, throwable);
            case ExternalIntegrationException failure -> logged(integrationName, failure);
            case RuntimeException failure -> logged(integrationName, failure);
            default -> unexpected(integrationName, throwable);
        };
    }

    private ExternalIntegrationException circuitOpen(final String integrationName,
                                                     final Throwable throwable) {
        log.warn("External integration circuit breaker is open [{}] status={}",
            integrationName, HttpStatus.SERVICE_UNAVAILABLE.value());
        return new ExternalIntegrationException(
            "External integration circuit breaker is open: " + integrationName,
            "integration.circuit-open",
            HttpStatus.SERVICE_UNAVAILABLE,
            throwable);
    }

    private ExternalIntegrationException logged(final String integrationName,
                                                final ExternalIntegrationException failure) {
        log.warn("External integration failed [{}] status={} exceptionType={}",
            integrationName, failure.getHttpStatus().value(),
            failure.getClass().getSimpleName());
        return failure;
    }

    private RuntimeException logged(final String integrationName,
                                    final RuntimeException failure) {
        log.warn("External integration failed [{}] exceptionType={}",
            integrationName, failure.getClass().getSimpleName());
        return failure;
    }

    private ExternalIntegrationException unexpected(final String integrationName,
                                                    final Throwable throwable) {
        log.warn("External integration failed [{}] exceptionType={}",
            integrationName, throwable.getClass().getSimpleName());
        return new ExternalIntegrationException(
            "External integration operation failed: " + integrationName,
            "integration.unexpected",
            HttpStatus.INTERNAL_SERVER_ERROR,
            throwable);
    }
}
