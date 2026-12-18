package com.buddy.api.units.clients.configs.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.commons.exceptions.RetryableExternalIntegrationException;
import com.buddy.api.integrations.clients.configs.resilience.ExternalFailureClassifier;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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

    @Test
    @DisplayName("should return classified failure unchanged from fallback")
    void fallback_whenClassifiedFailure_shouldReturnSameFailure() {
        final var classified = new ExternalIntegrationException(
            "Error in external service: future-provider", "integration.error",
            HttpStatus.BAD_REQUEST, null);

        final var failure = fallback.handle("future-provider", classified);

        assertThat(failure).isSameAs(classified);
    }

    @Test
    @DisplayName("should return unexpected runtime failure unchanged from fallback")
    void fallback_whenRuntimeFailure_shouldReturnSameFailure() {
        final var runtime = new IllegalStateException("broken client");

        final var failure = fallback.handle("future-provider", runtime);

        assertThat(failure).isSameAs(runtime);
    }

    @Test
    @DisplayName("should wrap checked failure as unexpected integration failure")
    void fallback_whenCheckedFailure_shouldWrapAsInternalServerError() {
        final var checked = new Exception("checked failure");

        final var failure = fallback.handle("future-provider", checked);

        assertThat(failure).isExactlyInstanceOf(ExternalIntegrationException.class);
        final var wrapped = (ExternalIntegrationException) failure;
        assertThat(wrapped.getHttpStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(wrapped.getFieldName()).isEqualTo("integration.unexpected");
        assertThat(wrapped.getCause()).isSameAs(checked);
        assertThat(wrapped.getMessage()).contains("future-provider");
    }

    @Test
    @DisplayName("should classify retryable transport failure without known cause as retryable")
    void classify_whenRetryableTransportFailure_shouldReturnRetryableFailure() {
        final Request request = Request.create(
            Request.HttpMethod.POST,
            "https://provider.example.test/resource",
            Map.of(),
            new byte[0],
            StandardCharsets.UTF_8);
        final var transport = new RetryableException(
            -1, "Transport failure", Request.HttpMethod.POST,
            new IOException("connection reset"), (Long) null, request);

        final var failure = classifier.classify(
            "future-provider", OperationSafety.IDEMPOTENT, transport);

        assertThat(failure).isExactlyInstanceOf(RetryableExternalIntegrationException.class);
        assertThat(failure.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failure.getCause()).isSameAs(transport);
    }
}
