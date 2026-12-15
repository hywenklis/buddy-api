package com.buddy.api.units.commons.configurations.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import feign.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

@DisplayName("Tests for FeignProperties")
class FeignPropertiesTest {

    @Test
    @DisplayName("Should apply safe defaults when all fields are null")
    void constructor_whenFieldsAreNull_shouldApplySafeDefaults() {
        final var properties = new FeignProperties(null, null, null, null);

        assertThat(properties.connectTimeoutMs()).isEqualTo(5000L);
        assertThat(properties.readTimeoutMs()).isEqualTo(10000L);
        assertThat(properties.followRedirects()).isFalse();
        assertThat(properties.loggerLevel()).isEqualTo(Logger.Level.BASIC);
    }

    @Test
    @DisplayName("Should preserve custom valid values")
    void constructor_whenValuesAreValid_shouldPreserveCustomValues() {
        final var properties = new FeignProperties(
            2500L,
            7500L,
            Boolean.TRUE,
            Logger.Level.HEADERS
        );

        assertThat(properties.connectTimeoutMs()).isEqualTo(2500L);
        assertThat(properties.readTimeoutMs()).isEqualTo(7500L);
        assertThat(properties.followRedirects()).isTrue();
        assertThat(properties.loggerLevel()).isEqualTo(Logger.Level.HEADERS);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -5000L})
    @DisplayName("Should fail fast when timeout values are non-positive")
    void constructor_whenTimeoutsAreNonPositive_shouldThrowIllegalArgumentException(
        final long invalidTimeout
    ) {
        assertThatThrownBy(() -> new FeignProperties(
            invalidTimeout,
            10000L,
            Boolean.FALSE,
            Logger.Level.NONE
        ))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("connectTimeoutMs must be greater than 0");

        assertThatThrownBy(() -> new FeignProperties(
            5000L,
            invalidTimeout,
            Boolean.FALSE,
            Logger.Level.NONE
        ))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("readTimeoutMs must be greater than 0");
    }

    @Test
    @DisplayName("Should bind safe defaults when buddy.feign properties are omitted")
    void binding_whenPropertiesAreOmitted_shouldBindSafeDefaults() {
        final var contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesBindingConfig.class);

        contextRunner.run(context -> {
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
        final var contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesBindingConfig.class)
            .withPropertyValues(
                "buddy.feign.connect-timeout-ms=3000",
                "buddy.feign.read-timeout-ms=8000",
                "buddy.feign.follow-redirects=true",
                "buddy.feign.logger-level=HEADERS"
            );

        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(FeignProperties.class);
            final FeignProperties properties = context.getBean(FeignProperties.class);
            assertThat(properties.connectTimeoutMs()).isEqualTo(3000L);
            assertThat(properties.readTimeoutMs()).isEqualTo(8000L);
            assertThat(properties.followRedirects()).isTrue();
            assertThat(properties.loggerLevel()).isEqualTo(Logger.Level.HEADERS);
        });
    }

    @Configuration
    @EnableConfigurationProperties(FeignProperties.class)
    static class PropertiesBindingConfig {
    }
}
