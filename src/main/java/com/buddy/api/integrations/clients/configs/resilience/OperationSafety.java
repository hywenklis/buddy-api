package com.buddy.api.integrations.clients.configs.resilience;

import java.util.Set;
import org.springframework.http.HttpStatus;

public enum OperationSafety {

    IDEMPOTENT(
        Set.of(HttpStatus.BAD_GATEWAY, HttpStatus.SERVICE_UNAVAILABLE,
            HttpStatus.GATEWAY_TIMEOUT),
        Set.of(TransportFailure.CONNECTION, TransportFailure.TIMEOUT,
            TransportFailure.RETRYABLE)),
    NON_IDEMPOTENT(
        Set.of(HttpStatus.SERVICE_UNAVAILABLE),
        Set.of(TransportFailure.CONNECTION));

    private final Set<HttpStatus> retryableStatuses;
    private final Set<TransportFailure> retryableTransportFailures;

    OperationSafety(final Set<HttpStatus> retryableStatuses,
                    final Set<TransportFailure> retryableTransportFailures) {
        this.retryableStatuses = retryableStatuses;
        this.retryableTransportFailures = retryableTransportFailures;
    }

    FailureOutcome classify(final HttpStatus status) {
        return retryableStatuses.contains(status)
            ? FailureOutcome.RETRYABLE
            : FailureOutcome.forStatus(status);
    }

    FailureOutcome classify(final TransportFailure failure) {
        return retryableTransportFailures.contains(failure)
            ? FailureOutcome.RETRYABLE
            : failure.outcome();
    }
}
