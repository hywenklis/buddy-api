package com.buddy.api.integrations.clients;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import com.buddy.api.commons.configurations.properties.ManagerApiProperties;
import com.buddy.api.commons.exceptions.ExternalIntegrationException;
import com.buddy.api.commons.exceptions.TransientExternalIntegrationException;
import com.buddy.api.integrations.clients.configs.FeignConfig;
import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.resilience.ExternalFailureClassifier;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.manager.ManagerResilientOperations;
import com.buddy.api.integrations.clients.manager.ManagerService;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.retry.autoconfigure.RetryAutoConfiguration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

@SpringBootTest(
    classes = ManagerApiResilienceIntegrationTest.TestConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@EnableWireMock({@ConfigureWireMock(port = 0, filesUnderClasspath = "")})
@TestPropertySource(properties = {
    "manager.api.base-url=http://127.0.0.1:${wiremock.server.port}/manager",
    "buddy.feign.connect-timeout-ms=1000",
    "buddy.feign.read-timeout-ms=300",
    "buddy.feign.follow-redirects=false",
    "buddy.feign.logger-level=BASIC"
})
@Isolated
@DisplayName("Manager API resilience integration tests")
class ManagerApiResilienceIntegrationTest {

    private static final String LOGIN_PATH = "/manager/v1/auth/login";
    private static final String GATEWAY_PATH = "/manager/v1/gateway";
    private static final String RESILIENCE_INSTANCE = "managerApi";
    private static final String LOGIN_INSTANCE = "managerApiLogin";

    @InjectWireMock
    private WireMockServer wireMockServer;

    @Autowired
    private ManagerService managerService;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @BeforeEach
    void resetCircuitBreaker() {
        wireMockServer.resetAll();
        circuitBreaker().reset();
        loginCircuitBreaker().reset();
        TestConfig.CACHED_TOKEN.set(null);
    }

    @AfterEach
    void resetCircuitBreakerAfterTest() {
        circuitBreaker().reset();
        loginCircuitBreaker().reset();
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
        assertThat(loginCircuitBreaker().getMetrics().getNumberOfFailedCalls()).isEqualTo(2);
        assertThat(loginCircuitBreaker().getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isZero();
        assertThat(circuitBreaker().getMetrics().getNumberOfSuccessfulCalls()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should send with cached token when login circuit is open")
    void sendEmail_whenLoginCircuitOpenAndTokenCached_shouldUseGateway() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse().withStatus(200)));
        sendEmail();
        loginCircuitBreaker().transitionToOpenState();

        sendEmail();

        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(LOGIN_PATH)));
        wireMockServer.verify(exactly(2), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    @DisplayName("Should reject login without calling gateway when login circuit is open")
    void sendEmail_whenLoginCircuitOpenAndNoCachedToken_shouldUseLoginFallback() {
        loginCircuitBreaker().transitionToOpenState();

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ExternalIntegrationException.class)
            .satisfies(ex -> {
                final ExternalIntegrationException exception = (ExternalIntegrationException) ex;
                assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(exception.getFieldName()).isEqualTo("integration.circuit-open");
            });

        wireMockServer.verify(exactly(0), postRequestedFor(urlEqualTo(LOGIN_PATH)));
        wireMockServer.verify(exactly(0), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
    }

    @Test
    @DisplayName("Should not retry gateway 400 or record it as circuit breaker failure")
    void sendEmail_whenGatewayReturns400_shouldNotRetryOrRecordFailure() {
        stubSuccessfulLogin();
        wireMockServer.stubFor(post(urlEqualTo(GATEWAY_PATH))
            .willReturn(aResponse().withStatus(400)));

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ExternalIntegrationException.class)
            .satisfies(ex -> assertThat(((ExternalIntegrationException) ex).getHttpStatus())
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
            .isInstanceOf(ExternalIntegrationException.class)
            .satisfies(ex -> assertThat(((ExternalIntegrationException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ExternalIntegrationException.class)
            .satisfies(ex -> {
                final ExternalIntegrationException exception = (ExternalIntegrationException) ex;
                assertThat(exception.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(exception.getFieldName()).isEqualTo("integration.circuit-open");
            });

        wireMockServer.verify(exactly(4), postRequestedFor(urlEqualTo(GATEWAY_PATH)));
        assertThat(circuitBreaker().getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(circuitBreaker().getMetrics().getNumberOfFailedCalls()).isEqualTo(4);

        assertThatThrownBy(this::sendEmail)
            .isExactlyInstanceOf(ExternalIntegrationException.class)
            .satisfies(ex -> assertThat(((ExternalIntegrationException) ex).getFieldName())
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
            .isExactlyInstanceOf(TransientExternalIntegrationException.class)
            .satisfies(ex -> assertThat(((ExternalIntegrationException) ex).getHttpStatus())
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

    private CircuitBreaker loginCircuitBreaker() {
        return circuitBreakerRegistry.circuitBreaker(LOGIN_INSTANCE);
    }

    @Configuration
    @EnableConfigurationProperties({FeignProperties.class, ManagerApiProperties.class})
    @ImportAutoConfiguration({
        AopAutoConfiguration.class,
        JacksonAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class,
        ValidationAutoConfiguration.class,
        FeignAutoConfiguration.class,
        CircuitBreakerAutoConfiguration.class,
        RetryAutoConfiguration.class
    })
    @EnableFeignClients(
        basePackages = "com.buddy.api.integrations.clients",
        defaultConfiguration = FeignConfig.class
    )
    @Import({ManagerService.class, ManagerResilientOperations.class, ApiClientExecutor.class,
        ExternalFailureClassifier.class,
        ExternalIntegrationFallback.class})
    static class TestConfig {

        static final java.util.concurrent.atomic.AtomicReference<String> CACHED_TOKEN =
            new java.util.concurrent.atomic.AtomicReference<>();

        @Bean
        @SuppressWarnings("unchecked")
        RedisTemplate<String, String> redisTemplate() {
            final RedisTemplate<String, String> redisTemplate = mock(RedisTemplate.class);
            final ValueOperations<String, String> valueOperations = mock(ValueOperations.class);
            final var cachedToken = CACHED_TOKEN;
            when(redisTemplate.opsForValue()).thenReturn(valueOperations);
            when(valueOperations.get(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(invocation -> cachedToken.get());
            org.mockito.Mockito.doAnswer(invocation -> {
                cachedToken.set(invocation.getArgument(1));
                return null;
            }).when(valueOperations).set(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(java.time.Duration.class));
            return redisTemplate;
        }
    }
}
