package com.buddy.api.units.clients.configs.executor;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;

import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientBadRequestException;
import com.buddy.api.integrations.clients.configs.exceptions.ClientUnauthorizedException;
import com.buddy.api.integrations.clients.configs.exceptions.GenericClientException;
import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.resilience.ExternalFailureClassifier;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

@DisplayName("Unit Tests for ApiClientExecutor")
class ApiClientExecutorTest {

    private ApiClientExecutor apiClientExecutor;
    private final String integrationName = "Test Integration name";

    @BeforeEach
    void setUp() {
        apiClientExecutor = new ApiClientExecutor(new ExternalFailureClassifier());
    }

    @Nested
    @DisplayName("Success Scenarios")
    class SuccessScenarios {

        @Test
        @DisplayName("should return the result of the action when it executes successfully")
        void execute_whenActionSucceeds_shouldReturnValue() {
            final String expectedResult = "Success";
            Supplier<String> successfulAction = () -> expectedResult;

            String actualResult = apiClientExecutor.execute(
                integrationName, OperationSafety.IDEMPOTENT, successfulAction);

            assertThat(actualResult).isEqualTo(expectedResult);
        }
    }

    @Nested
    @DisplayName("Failure Scenarios")
    class FailureScenarios {

        @Test
        @DisplayName("should catch ClientUnauthorizedException and throw ManagerApiException")
        void execute_whenActionThrowsClientUnauthorizedException_shouldThrowManagerApiException() {
            final var cause = new ClientUnauthorizedException("Auth Error", "{}", 401);
            Supplier<Void> failingAction = () -> {
                throw cause;
            };

            assertThatThrownBy(() -> apiClientExecutor.execute(
                integrationName, OperationSafety.IDEMPOTENT, failingAction))
                .isInstanceOf(ExternalIntegrationException.class)
                .hasMessage("Authentication failed for external service: " + integrationName)
                .satisfies(ex -> {
                    final var managerApiException = (ExternalIntegrationException) ex;

                    assertThat(managerApiException.getFieldName())
                        .isEqualTo("integration.credentials");

                    assertThat(managerApiException.getHttpStatus())
                        .isEqualTo(HttpStatus.UNAUTHORIZED);
                });
        }

        @Test
        @DisplayName("should catch ClientBadRequestException and throw ManagerApiException")
        void execute_whenActionThrowsClientBadRequestException_shouldThrowManagerApiException() {
            final var cause = new ClientBadRequestException("Bad Request", "{}", 400);
            Supplier<Void> failingAction = () -> {
                throw cause;
            };

            assertThatThrownBy(() -> apiClientExecutor.execute(
                integrationName, OperationSafety.IDEMPOTENT, failingAction))
                .isInstanceOf(ExternalIntegrationException.class)
                .hasMessage("Invalid request for external service: " + integrationName)
                .satisfies(ex -> {
                    final var managerApiException = (ExternalIntegrationException) ex;

                    assertThat(managerApiException.getFieldName())
                        .isEqualTo("integration.request");

                    assertThat(managerApiException.getHttpStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST);
                });
        }

        @Test
        @DisplayName("should catch GenericClientException and throw ManagerApiException")
        void execute_whenActionThrowsGenericClientException_shouldThrowManagerApiException() {
            final var cause = new GenericClientException("Server Error", "{}", 503);
            Supplier<Void> failingAction = () -> {
                throw cause;
            };

            assertThatThrownBy(() -> apiClientExecutor.execute(
                integrationName, OperationSafety.IDEMPOTENT, failingAction))
                .isInstanceOf(ExternalIntegrationException.class)
                .hasMessage("Transient failure in external service: " + integrationName)
                .satisfies(ex -> {
                    final var managerApiException = (ExternalIntegrationException) ex;

                    assertThat(managerApiException.getFieldName())
                        .isEqualTo("integration.transient");

                    assertThat(managerApiException.getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                });
        }

        @ParameterizedTest
        @CsvSource({
            "IDEMPOTENT, 502, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException",
            "IDEMPOTENT, 503, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException",
            "IDEMPOTENT, 504, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException",
            "NON_IDEMPOTENT, 502, "
                + "com.buddy.api.commons.exceptions.TransientExternalIntegrationException",
            "NON_IDEMPOTENT, 503, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException",
            "NON_IDEMPOTENT, 504, "
                + "com.buddy.api.commons.exceptions.TransientExternalIntegrationException",
            "IDEMPOTENT, 500, "
                + "com.buddy.api.commons.exceptions.TransientExternalIntegrationException",
            "NON_IDEMPOTENT, 400, com.buddy.api.commons.exceptions.ExternalIntegrationException"
        })
        @DisplayName("should classify HTTP failures by operation and status")
        void execute_whenHttpFailure_shouldClassifyByOperationAndStatus(
            final OperationSafety operation,
            final int status,
            final Class<? extends ExternalIntegrationException> expectedType
        ) {
            Supplier<Void> failingAction = () -> {
                throw new GenericClientException("Failure", "{}", status);
            };

            assertThatThrownBy(
                () -> apiClientExecutor.execute(integrationName, operation, failingAction))
                .isExactlyInstanceOf(expectedType)
                .satisfies(ex -> assertThat(
                        ((ExternalIntegrationException) ex).getHttpStatus().value())
                    .isEqualTo(status));
        }

        @ParameterizedTest
        @CsvSource({
            "IDEMPOTENT, CONNECT, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException, 503",
            "NON_IDEMPOTENT, CONNECT, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException, 503",
            "IDEMPOTENT, TIMEOUT, "
                + "com.buddy.api.commons.exceptions.RetryableExternalIntegrationException, 504",
            "NON_IDEMPOTENT, TIMEOUT, "
                + "com.buddy.api.commons.exceptions.TransientExternalIntegrationException, 504"
        })
        @DisplayName("should classify transport failures by operation and cause")
        void execute_whenTransportFailure_shouldClassifyByOperationAndCause(
            final OperationSafety operation,
            final String failureKind,
            final Class<? extends ExternalIntegrationException> expectedType,
            final int expectedStatus
        ) {
            final Throwable cause = "CONNECT".equals(failureKind)
                ? new ConnectException("refused")
                : new SocketTimeoutException("read timed out");
            final Request request = Request.create(
                Request.HttpMethod.POST,
                "https://manager.example.test/v1/gateway",
                Map.of(),
                new byte[0],
                StandardCharsets.UTF_8);
            final RetryableException transportFailure = new RetryableException(
                -1, "Transport failure", Request.HttpMethod.POST, cause, (Long) null, request);
            Supplier<Void> failingAction = () -> {
                throw transportFailure;
            };

            assertThatThrownBy(
                () -> apiClientExecutor.execute(integrationName, operation, failingAction))
                .isExactlyInstanceOf(expectedType)
                .satisfies(ex -> assertThat(
                        ((ExternalIntegrationException) ex).getHttpStatus().value())
                    .isEqualTo(expectedStatus));
        }

        @Test
        @DisplayName(
            "should catch feign.FeignException and throw ManagerApiException with 500 status"
        )
        void execute_whenActionThrowsUnexpectedException_shouldThrowManagerApiException() {
            final var cause = org.mockito.Mockito.mock(FeignException.class);
            Supplier<Void> failingAction = () -> {
                throw cause;
            };

            assertThatThrownBy(() -> apiClientExecutor.execute(
                integrationName, OperationSafety.IDEMPOTENT, failingAction))
                .isInstanceOf(ExternalIntegrationException.class)
                .hasMessage(
                    "Unexpected error while communicating with external service: " + integrationName
                )
                .satisfies(ex -> {
                    final var managerApiException = (ExternalIntegrationException) ex;
                    assertThat(managerApiException.getFieldName())
                        .isEqualTo("integration.unexpected");

                    assertThat(managerApiException.getHttpStatus())
                        .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
                });
        }
    }
}
