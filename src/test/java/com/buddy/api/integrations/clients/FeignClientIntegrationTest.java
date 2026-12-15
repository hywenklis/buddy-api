package com.buddy.api.integrations.clients;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import com.buddy.api.integrations.clients.configs.FeignConfig;
import com.buddy.api.integrations.clients.configs.exceptions.GenericClientException;
import com.buddy.api.integrations.clients.manager.ManagerClient;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import com.github.tomakehurst.wiremock.WireMockServer;
import feign.RetryableException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

@SpringBootTest(
    classes = FeignClientIntegrationTest.TestConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@EnableWireMock({@ConfigureWireMock(port = 0, filesUnderClasspath = "")})
@TestPropertySource(properties = {
    "manager.api.base-url=http://127.0.0.1:${wiremock.server.port}/manager",
    "buddy.feign.connect-timeout-ms=1000",
    "buddy.feign.read-timeout-ms=800",
    "buddy.feign.follow-redirects=false",
    "buddy.feign.logger-level=BASIC"
})
@DisplayName("ManagerClient Feign integration tests")
@Isolated
class FeignClientIntegrationTest {

    private static final String LOGIN_PATH = "/manager/v1/auth/login";
    private static final String REDIRECT_TARGET = "/manager/v1/redirected";

    @InjectWireMock
    private WireMockServer wireMockServer;

    @Autowired
    private ManagerClient managerClient;

    @BeforeEach
    void resetWireMock() {
        wireMockServer.resetAll();
    }

    @Test
    @DisplayName("Should deserialize JSON response on 200 OK")
    void login_whenServerReturnsOk_shouldDeserializeResponse() {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"token\":\"jwt-token-123\",\"expiresIn\":3600}")));

        final ManagerAuthResponse response = managerClient.login(
            new ManagerAuthRequest("user@buddy.com", "secret", false),
            "buddy-test",
            "127.0.0.1"
        );

        assertThat(response.token()).isEqualTo("jwt-token-123");
        assertThat(response.expiresIn()).isEqualTo(3600L);
    }

    @Test
    @DisplayName("Should abort slow HTTP response when read timeout is exceeded")
    void login_whenResponseExceedsReadTimeout_shouldAbortBeforeServerDelay() {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(3000)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"token\":\"late-token\",\"expiresIn\":3600}")));

        final long startNanos = System.nanoTime();
        assertThatThrownBy(() -> managerClient.login(
            new ManagerAuthRequest("user@buddy.com", "secret", false),
            "buddy-test",
            "127.0.0.1"
        ))
            .isInstanceOf(RetryableException.class)
            .hasCauseInstanceOf(SocketTimeoutException.class);
        final long elapsedMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();

        assertThat(elapsedMs).isLessThan(2400L);
    }

    @ParameterizedTest
    @CsvSource({
        "400, com.buddy.api.integrations.clients.configs.exceptions.ClientBadRequestException",
        "401, com.buddy.api.integrations.clients.configs.exceptions.ClientUnauthorizedException",
        "403, com.buddy.api.integrations.clients.configs.exceptions.ClientUnauthorizedException",
        "404, com.buddy.api.integrations.clients.configs.exceptions.ClientNotFoundException",
        "500, com.buddy.api.integrations.clients.configs.exceptions.GenericClientException"
    })
    @DisplayName("Should decode HTTP errors using centralized CustomErrorDecoder")
    void login_whenServerReturnsHttpError_shouldApplyCentralCustomErrorDecoder(
        final int status,
        final Class<? extends RuntimeException> expectedExceptionType
    ) {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .willReturn(aResponse()
                .withStatus(status)
                .withBody("upstream-error-" + status)));

        assertThatThrownBy(() -> managerClient.login(
            new ManagerAuthRequest("user@buddy.com", "secret", false),
            "buddy-test",
            "127.0.0.1"
        ))
            .isInstanceOf(expectedExceptionType);
    }

    @Test
    @DisplayName("Should not follow HTTP redirects when followRedirects is false")
    void login_whenServerRedirects_shouldNotFollowRedirect() {
        wireMockServer.stubFor(post(urlEqualTo(LOGIN_PATH))
            .willReturn(aResponse()
                .withStatus(302)
                .withHeader("Location", REDIRECT_TARGET)));

        assertThatThrownBy(() -> managerClient.login(
            new ManagerAuthRequest("user@buddy.com", "secret", false),
            "buddy-test",
            "127.0.0.1"
        ))
            .isInstanceOf(GenericClientException.class)
            .extracting(ex -> ((GenericClientException) ex).getStatus())
            .isEqualTo(302);

        wireMockServer.verify(exactly(1), postRequestedFor(urlEqualTo(LOGIN_PATH)));
        wireMockServer.verify(exactly(0), getRequestedFor(urlEqualTo(REDIRECT_TARGET)));
    }

    @Configuration
    @EnableConfigurationProperties(FeignProperties.class)
    @ImportAutoConfiguration({
        JacksonAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class,
        ValidationAutoConfiguration.class,
        FeignAutoConfiguration.class
    })
    @EnableFeignClients(
        basePackages = "com.buddy.api.integrations.clients",
        defaultConfiguration = FeignConfig.class
    )
    static class TestConfig {
    }
}
