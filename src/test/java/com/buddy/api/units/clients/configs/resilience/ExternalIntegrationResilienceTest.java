package com.buddy.api.units.clients.configs.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.commons.exceptions.RetryableExternalIntegrationException;
import com.buddy.api.integrations.clients.configs.resilience.ExternalFailureClassifier;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

@DisplayName("Unit Tests for generic external integration resilience")
class ExternalIntegrationResilienceTest {

    private final ExternalFailureClassifier classifier = new ExternalFailureClassifier();
    private final ExternalIntegrationFallback fallback = new ExternalIntegrationFallback();

    @Test
    @DisplayName("should classify failures for any integration by operation safety")
    void classify_whenAnotherIntegration_shouldReuseGenericPolicy() {
        final var failure = classifier.classify(
            "future-provider", OperationSafety.IDEMPOTENT, 503, new RuntimeException());

        assertThat(failure).isExactlyInstanceOf(RetryableExternalIntegrationException.class);
        assertThat(failure.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failure.getMessage()).contains("future-provider");
    }

    @Test
    @DisplayName("should translate open circuit for any integration without faking success")
    void fallback_whenCircuitOpen_shouldReturnServiceUnavailable() {
        final var circuitBreaker = CircuitBreaker.ofDefaults("futureProvider");
        circuitBreaker.transitionToOpenState();

        final var failure = fallback.handle(
            "future-provider", CallNotPermittedException.createCallNotPermittedException(
                circuitBreaker));

        assertThat(failure).isInstanceOf(ExternalIntegrationException.class);
        assertThat(((ExternalIntegrationException) failure).getHttpStatus())
            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
