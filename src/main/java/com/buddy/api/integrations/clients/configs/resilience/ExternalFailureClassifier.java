package com.buddy.api.integrations.clients.configs.resilience;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ExternalFailureClassifier {

    public ExternalIntegrationException classify(final String integrationName,
                                                 final OperationSafety safety,
                                                 final int status,
                                                 final Throwable cause) {
        final HttpStatus httpStatus = HttpStatus.valueOf(status);
        log.warn("External service failure in [{}] safety={} status={}",
            integrationName, safety, status);
        return safety.classify(httpStatus).toException(integrationName, httpStatus, cause);
    }

    public ExternalIntegrationException classify(final String integrationName,
                                                 final OperationSafety safety,
                                                 final FeignException cause) {
        final TransportFailure failure = TransportFailure.from(cause);
        log.warn("Transport failure in [{}] safety={} status={} exceptionType={}",
            integrationName, safety, failure.status().value(),
            cause.getClass().getSimpleName());
        return safety.classify(failure)
            .toException(integrationName, failure.status(), cause);
    }
}
