package com.buddy.api.integrations.clients;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.buddy.api.commons.exceptions.ManagerApiException;
import com.buddy.api.commons.exceptions.TransientManagerApiException;
import com.buddy.api.integrations.IntegrationTestAbstract;
import com.buddy.api.integrations.clients.manager.ManagerService;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
    "buddy.feign.connect-timeout-ms=1000",
    "buddy.feign.read-timeout-ms=300"
})
@DisplayName("Manager API resilience integration tests")
class ManagerApiResilienceIntegrationTest extends IntegrationTestAbstract {

    private static final String LOGIN_PATH = "/manager/v1/auth/login";
    private static final String GATEWAY_PATH = "/manager/v1/gateway";
    private static final String RESILIENCE_INSTANCE = "managerApi";

    @Autowired
    private ManagerService managerService;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void resetCircuitBreaker() {
        circuitBreaker().reset();
    }

    @AfterEach
    void resetCircuitBreakerAfterTest() {
        circuitBreaker().reset();
    }

    @Test
    @DisplayName("Should retry gateway 503 responses and succeed on third attempt")
    void sendEmail_whenGatewayReturns503Twice_shouldRetryAndSucceed() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .inScenario("gateway-retry")
            .whenScenarioStateIs(STARTED)
            .willReturn(aResponse().withStatus(503))
            .willSetStateTo("second-attempt"));
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .inScenario("gateway-retry")
            .whenScenarioStateIs("second-attempt")
            .willReturn(aResponse().withStatus(503))
            .willSetStateTo("third-attempt"));
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .inScenario("gateway-retry")
            .whenScenarioStateIs("third-attempt")
            .willReturn(aResponse().withStatus(200)));

        sendEmail();

        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(LOGIN_PATH)));
        wireMockServer.verify(exactly(3), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isEqualTo(2);
        assertThat(circuitBreaker().getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should retry login 503 responses before sending email")
    void sendEmail_whenLoginReturns503Twice_shouldRetryLoginAndSucceed() {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .inScenario("login-retry")
            .whenScenarioStateIs(STARTED)
            .willReturn(aResponse().withStatus(503))
            .willSetStateTo("second-attempt"));
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .inScenario("login-retry")
            .whenScenarioStateIs("second-attempt")
            .willReturn(aResponse().withStatus(503))
            .willSetStateTo("third-attempt"));
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .inScenario("login-retry")
            .whenScenarioStateIs("third-attempt")
            .willReturn(successfulLoginResponse()));
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse().withStatus(200)));

        sendEmail();

        wireMockServer.verify(exactly(3), postRequestedFor(urlEqualTo(LOGIN_PATH)));
        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
    }

    @Test
    @DisplayName("Should not retry gateway 400 or record it as circuit breaker failure")
    void sendEmail_whenGatewayReturns400_shouldNotRetryOrRecordFailure() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse().withStatus(400)));

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ManagerApiException.class)
            .satisfies(ex -> assertThat(((ManagerApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST));

        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isZero();
        assertThat(circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("Should open circuit after recorded attempts and reject without calling gateway")
    void sendEmail_whenGatewayKeepsReturning503_shouldOpenCircuitAndUseFallback() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(this::sendEmail)
            .isInstanceOf(ManagerApiException.class)
            .satisfies(ex -> assertThat(((ManagerApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ManagerApiException.class)
            .satisfies(ex -> {
                final ManagerApiException exception = (ManagerApiException) ex;
                assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(exception.getFieldName()).isEqualTo("integration.circuit-open");
            });

        wireMockServer.verify(exactly(4), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isEqualTo(4);

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ManagerApiException.class)
            .satisfies(ex -> assertThat(((ManagerApiException) ex).getFieldName())
                .isEqualTo("integration.circuit-open"));

        wireMockServer.verify(exactly(4), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
    }

    @Test
    @DisplayName("Should not retry email after ambiguous read timeout")
    void sendEmail_whenGatewayTimesOut_shouldNotRetry() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(2000)));

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(TransientManagerApiException.class)
            .satisfies(ex -> assertThat(((ManagerApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.GATEWAY_TIMEOUT));

        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isEqualTo(1);
    }

    private void sendEmail() {
        managerService.sendEmailNotification(
            List.of("recipient@example.com"),
            "no-reply@example.com",
            "Subject",
            "<p>Body</p>"
        );
    }

    private void stubSuccessfulLogin() {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .willReturn(successfulLoginResponse()));
    }

    private com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder
        successfulLoginResponse() {
        return aResponse()
            .withStatus(200)
            .withHeader("Content-Type", "application/json")
            .withBody("{\"token\":\"manager-token\",\"expiresIn\":3600000}");
    }

    private CircuitBreaker circuitBreaker() {
        return circuitBreakerRegistry.circuitBreaker(RESILIENCE_INSTANCE);
    }
}
