package com.buddy.api.units.commons.configurations.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import feign.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

@DisplayName("Tests for FeignProperties")
class FeignPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        .withUserConfiguration(PropertiesBindingConfig.class);

    @Test
    @DisplayName("Should bind @DefaultValue defaults when buddy.feign properties are omitted")
    void binding_whenPropertiesAreOmitted_shouldBindSafeDefaults() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(FeignProperties.class);
            final FeignProperties properties = context.getBean(FeignProperties.class);
            assertThat(properties.connectTimeoutMs()).isEqualTo(5000L);
            assertThat(properties.readTimeoutMs()).isEqualTo(10000L);
            assertThat(properties.followRedirects()).isFalse();
            assertThat(properties.loggerLevel()).isEqualTo(Logger.Level.BASIC);
        });
    }

    @Test
    @DisplayName("Should bind buddy.feign properties from Spring environment")
    void binding_whenPropertiesAreConfigured_shouldBindRecordFields() {
        contextRunner
            .withPropertyValues(
                "buddy.feign.connect-timeout-ms=3000",
                "buddy.feign.read-timeout-ms=8000",
                "buddy.feign.follow-redirects=true",
                "buddy.feign.logger-level=HEADERS"
            )
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).hasSingleBean(FeignProperties.class);
                final FeignProperties properties = context.getBean(FeignProperties.class);
                assertThat(properties.connectTimeoutMs()).isEqualTo(3000L);
                assertThat(properties.readTimeoutMs()).isEqualTo(8000L);
                assertThat(properties.followRedirects()).isTrue();
                assertThat(properties.loggerLevel()).isEqualTo(Logger.Level.HEADERS);
            });
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -5000L})
    @DisplayName("Should fail startup validation when connectTimeoutMs is non-positive")
    void binding_whenConnectTimeoutIsNonPositive_shouldFailContextStartup(
        final long invalidTimeout
    ) {
        contextRunner
            .withPropertyValues("buddy.feign.connect-timeout-ms=" + invalidTimeout)
            .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -5000L})
    @DisplayName("Should fail startup validation when readTimeoutMs is non-positive")
    void binding_whenReadTimeoutIsNonPositive_shouldFailContextStartup(
        final long invalidTimeout
    ) {
        contextRunner
            .withPropertyValues("buddy.feign.read-timeout-ms=" + invalidTimeout)
            .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(FeignProperties.class)
    static class PropertiesBindingConfig {
    }
}
