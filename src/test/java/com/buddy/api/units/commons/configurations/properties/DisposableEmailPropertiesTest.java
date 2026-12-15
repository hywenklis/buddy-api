package com.buddy.api.units.commons.configurations.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.configurations.properties.DisposableEmailProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

@DisplayName("Tests for DisposableEmailProperties")
class DisposableEmailPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        .withUserConfiguration(PropertiesBindingConfig.class);

    @Test
    @DisplayName("Should bind @DefaultValue defaults when disposable-email properties are omitted")
    void binding_whenPropertiesAreOmitted_shouldBindDefaults() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(DisposableEmailProperties.class);
            final var properties = context.getBean(DisposableEmailProperties.class);
            assertThat(properties.blocklistUrl()).isEqualTo(
                "https://raw.githubusercontent.com/disposable-email-domains/"
                    + "disposable-email-domains/refs/heads/main/disposable_email_blocklist.conf"
            );
            assertThat(properties.syncEnabled()).isTrue();
            assertThat(properties.connectTimeoutMs()).isEqualTo(3000L);
            assertThat(properties.readTimeoutMs()).isEqualTo(5000L);
            assertThat(properties.refreshIntervalMs()).isEqualTo(86400000L);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "file:///etc/passwd", "classpath:domains.txt"})
    @DisplayName("Should fail startup validation when blocklistUrl is blank or non-http")
    void binding_whenBlocklistUrlIsInvalid_shouldFailStartup(final String invalidUrl) {
        contextRunner
            .withPropertyValues("buddy.security.disposable-email.blocklist-url=" + invalidUrl)
            .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -100L})
    @DisplayName(
        "Should fail startup validation when timeouts or refresh interval are non-positive"
    )
    void binding_whenDurationsAreNonPositive_shouldFailStartup(final long invalidValue) {
        contextRunner
            .withPropertyValues(
                "buddy.security.disposable-email.connect-timeout-ms=" + invalidValue
            )
            .run(context -> assertThat(context).hasFailed());

        contextRunner
            .withPropertyValues("buddy.security.disposable-email.read-timeout-ms=" + invalidValue)
            .run(context -> assertThat(context).hasFailed());

        contextRunner
            .withPropertyValues(
                "buddy.security.disposable-email.refresh-interval-ms=" + invalidValue
            )
            .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(DisposableEmailProperties.class)
    static class PropertiesBindingConfig {
    }
}
