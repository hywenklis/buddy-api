package com.buddy.api.integrations.clients.configs.resilience;

import feign.RetryableException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;

enum TransportFailure {

    CONNECTION(HttpStatus.SERVICE_UNAVAILABLE, FailureOutcome.TRANSIENT,
        Set.of(ConnectException.class, UnknownHostException.class,
            NoRouteToHostException.class)),
    TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, FailureOutcome.TRANSIENT,
        Set.of(SocketTimeoutException.class)),
    RETRYABLE(HttpStatus.SERVICE_UNAVAILABLE, FailureOutcome.TRANSIENT, Set.of()),
    UNKNOWN(HttpStatus.INTERNAL_SERVER_ERROR, FailureOutcome.UNEXPECTED, Set.of());

    private final HttpStatus statusValue;
    private final FailureOutcome outcomeValue;
    private final Set<Class<? extends Throwable>> causeTypes;

    TransportFailure(final HttpStatus status,
                     final FailureOutcome outcome,
                     final Set<Class<? extends Throwable>> causeTypes) {
        this.statusValue = status;
        this.outcomeValue = outcome;
        this.causeTypes = causeTypes;
    }

    static TransportFailure from(final Throwable throwable) {
        return Stream.of(values())
            .filter(failure -> failure.matches(throwable))
            .findFirst()
            .orElseGet(() -> throwable instanceof RetryableException ? RETRYABLE : UNKNOWN);
    }

    HttpStatus status() {
        return statusValue;
    }

    FailureOutcome outcome() {
        return outcomeValue;
    }

    private boolean matches(final Throwable throwable) {
        return causeTypes.stream().anyMatch(type -> hasCause(throwable, type));
    }

    private boolean hasCause(final Throwable throwable,
                             final Class<? extends Throwable> causeType) {
        return Stream.iterate(throwable, current -> current != null, Throwable::getCause)
            .anyMatch(causeType::isInstance);
    }
}
