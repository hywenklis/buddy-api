package com.buddy.api.integrations.commons.configurations.annotations.validators;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailBlocklistService;
import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailValidator;
import com.buddy.api.commons.configurations.properties.DisposableEmailProperties;
import com.github.tomakehurst.wiremock.WireMockServer;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

@SpringBootTest(
    classes = DisposableEmailBlocklistIntegrationTest.TestConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
@EnableWireMock({@ConfigureWireMock(port = 0, filesUnderClasspath = "")})
@TestPropertySource(properties = {
    "buddy.security.disposable-email.blocklist-url="
        + "http://127.0.0.1:${wiremock.server.port}/disposable-email-blocklist.conf",
    "buddy.security.disposable-email.sync-enabled=false",
    "buddy.security.disposable-email.connect-timeout-ms=1000",
    "buddy.security.disposable-email.read-timeout-ms=800",
    "buddy.security.disposable-email.refresh-interval-ms=86400000"
})
@DisplayName("DisposableEmailBlocklistService WireMock integration tests")
@Isolated
class DisposableEmailBlocklistIntegrationTest {

    private static final String BLOCKLIST_PATH = "/disposable-email-blocklist.conf";

    @InjectWireMock
    private WireMockServer wireMockServer;

    @Autowired
    private DisposableEmailBlocklistService blocklistService;

    @Autowired
    private DisposableEmailValidator validator;

    @BeforeEach
    void resetWireMock() {
        wireMockServer.resetAll();
    }

    @Test
    @DisplayName("Should refresh domains from remote HTTP blocklist and block matching subdomains")
    void refresh_whenRemoteReturnsBlocklist_shouldUpdateStoreAndRejectDisposableDomains() {
        wireMockServer.stubFor(get(urlEqualTo(BLOCKLIST_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withBody(
                    "# Official community blocklist\n\n  Mailinator.com  \n10minutemail.com\n"
                )));

        blocklistService.refresh();

        assertThat(blocklistService.size()).isEqualTo(2);
        assertThat(validator.isValid("user@mailinator.com", null)).isFalse();
        assertThat(validator.isValid("USER@MAILINATOR.COM", null)).isFalse();
        assertThat(validator.isValid("user@sub.mailinator.com", null)).isFalse();
        assertThat(validator.isValid("user@gmail.com", null)).isTrue();
    }

    @Test
    @DisplayName("Should preserve existing domains and fail open when remote returns HTTP error")
    void refresh_whenRemoteReturnsError_shouldPreserveExistingDomainsAndFailOpen() {
        wireMockServer.stubFor(get(urlEqualTo(BLOCKLIST_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withBody("yopmail.com\n")));
        blocklistService.refresh();
        assertThat(validator.isValid("user@yopmail.com", null)).isFalse();

        wireMockServer.stubFor(get(urlEqualTo(BLOCKLIST_PATH))
            .willReturn(aResponse().withStatus(500)));
        blocklistService.refresh();

        assertThat(validator.isValid("user@yopmail.com", null)).isFalse();
        assertThat(validator.isValid("user@gmail.com", null)).isTrue();
    }

    @Test
    @DisplayName("Should abort slow sync within readTimeoutMs and keep service healthy fail-open")
    void refresh_whenRemoteExceedsReadTimeout_shouldAbortWithoutThrowing() {
        wireMockServer.stubFor(get(urlEqualTo(BLOCKLIST_PATH))
            .willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(2200)
                .withBody("tempmail.com\n")));

        final long startNanos = System.nanoTime();
        blocklistService.refresh();
        final long elapsedMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();

        assertThat(elapsedMs).isLessThan(1900L);
        assertThat(validator.isValid("user@gmail.com", null)).isTrue();
    }

    @Test
    @DisplayName("Should stay fail-open on empty store when initial scheduled sync fails")
    void scheduledRefresh_whenStoreIsEmptyAndRemoteFails_shouldRemainFailOpen() {
        wireMockServer.stubFor(get(urlEqualTo(BLOCKLIST_PATH))
            .willReturn(aResponse().withStatus(503)));
        final var emptyService = new DisposableEmailBlocklistService(
            new DisposableEmailProperties(
                wireMockServer.baseUrl() + BLOCKLIST_PATH,
                true,
                1000L,
                800L,
                86400000L
            )
        );
        final var emptyValidator = new DisposableEmailValidator(emptyService);

        emptyService.scheduledRefresh();

        assertThat(emptyService.size()).isZero();
        assertThat(emptyValidator.isValid("user@mailinator.com", null)).isTrue();
    }

    @Configuration
    @EnableConfigurationProperties(DisposableEmailProperties.class)
    @Import({DisposableEmailBlocklistService.class, DisposableEmailValidator.class})
    static class TestConfig {
    }
}
