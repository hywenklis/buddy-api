package com.buddy.api.units.integrations.clients.configs;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import com.buddy.api.integrations.clients.configs.FeignConfig;
import com.buddy.api.integrations.clients.configs.error.CustomErrorDecoder;
import com.buddy.api.integrations.clients.manager.ManagerClient;
import feign.Logger;
import feign.Request;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClientFactory;
import org.springframework.context.annotation.Configuration;

@DisplayName("Tests for FeignConfig")
class FeignConfigTest {

    private static final String MANAGER_CLIENT_NAME = "managerClient";

    private final FeignConfig feignConfig = new FeignConfig();

    @Test
    @DisplayName("Should build Request.Options using configured FeignProperties")
    void feignRequestOptions_shouldUseConfiguredProperties() {
        final var properties = new FeignProperties(2500L, 7500L, Boolean.TRUE, Logger.Level.NONE);

        final Request.Options options = feignConfig.feignRequestOptions(properties);

        assertThat(options.connectTimeoutMillis()).isEqualTo(2500);
        assertThat(options.readTimeoutMillis()).isEqualTo(7500);
        assertThat(options.isFollowRedirects()).isTrue();
    }

    @Test
    @DisplayName("Should return Logger.Level from FeignProperties")
    void feignLoggerLevel_shouldReturnConfiguredLoggerLevel() {
        final var properties = new FeignProperties(5000L, 10000L, Boolean.FALSE,
            Logger.Level.HEADERS);

        final Logger.Level level = feignConfig.feignLoggerLevel(properties);

        assertThat(level).isEqualTo(Logger.Level.HEADERS);
    }

    @Test
    @DisplayName("Should create CustomErrorDecoder instance")
    void customErrorDecoder_shouldReturnCustomErrorDecoder() {
        final ErrorDecoder decoder = feignConfig.customErrorDecoder();

        assertThat(decoder).isInstanceOf(CustomErrorDecoder.class);
    }

    @Test
    @DisplayName("Should disable Feign internal retryer")
    void feignRetryer_shouldNeverRetry() {
        assertThat(feignConfig.feignRetryer()).isSameAs(Retryer.NEVER_RETRY);
    }

    @Test
    @DisplayName("Should wire FeignConfig as defaultConfiguration for ManagerClient")
    void contextWiring_shouldConfigureManagerClientViaDefaultConfiguration() {
        final var contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                JacksonAutoConfiguration.class,
                FeignAutoConfiguration.class
            ))
            .withUserConfiguration(FeignClientsWiringConfig.class)
            .withPropertyValues(
                "manager.api.base-url=http://localhost:8089",
                "buddy.feign.connect-timeout-ms=3500",
                "buddy.feign.read-timeout-ms=9000",
                "buddy.feign.follow-redirects=true",
                "buddy.feign.logger-level=HEADERS"
            );

        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(ManagerClient.class);
            assertThat(context).hasSingleBean(FeignClientFactory.class);
            assertThat(context.getBeansOfType(Request.Options.class)).isEmpty();
            assertThat(context.getBeansOfType(Logger.Level.class)).isEmpty();
            assertThat(context.getBeansOfType(ErrorDecoder.class)).isEmpty();

            final FeignClientFactory factory = context.getBean(FeignClientFactory.class);
            final Request.Options options =
                factory.getInstance(MANAGER_CLIENT_NAME, Request.Options.class);
            final Logger.Level loggerLevel =
                factory.getInstance(MANAGER_CLIENT_NAME, Logger.Level.class);
            final ErrorDecoder errorDecoder =
                factory.getInstance(MANAGER_CLIENT_NAME, ErrorDecoder.class);
            final Retryer retryer =
                factory.getInstance(MANAGER_CLIENT_NAME, Retryer.class);

            assertThat(options.connectTimeoutMillis()).isEqualTo(3500);
            assertThat(options.readTimeoutMillis()).isEqualTo(9000);
            assertThat(options.isFollowRedirects()).isTrue();
            assertThat(loggerLevel).isEqualTo(Logger.Level.HEADERS);
            assertThat(errorDecoder).isInstanceOf(CustomErrorDecoder.class);
            assertThat(retryer).isSameAs(Retryer.NEVER_RETRY);
        });
    }

    @Test
    @DisplayName("Should wire safe defaults for ManagerClient when buddy.feign is omitted")
    void contextWiring_whenPropertiesOmitted_shouldUseSafeDefaults() {
        final var contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                JacksonAutoConfiguration.class,
                FeignAutoConfiguration.class
            ))
            .withUserConfiguration(FeignClientsWiringConfig.class)
            .withPropertyValues("manager.api.base-url=http://localhost:8089");

        contextRunner.run(context -> {
            final FeignClientFactory factory = context.getBean(FeignClientFactory.class);
            final Request.Options options =
                factory.getInstance("managerClient", Request.Options.class);
            final Logger.Level loggerLevel =
                factory.getInstance("managerClient", Logger.Level.class);

            assertThat(options.connectTimeoutMillis()).isEqualTo(5000);
            assertThat(options.readTimeoutMillis()).isEqualTo(10000);
            assertThat(options.isFollowRedirects()).isFalse();
            assertThat(loggerLevel).isEqualTo(Logger.Level.BASIC);
        });
    }

    @Configuration
    @EnableConfigurationProperties(FeignProperties.class)
    @EnableFeignClients(clients = ManagerClient.class, defaultConfiguration = FeignConfig.class)
    static class FeignClientsWiringConfig {
    }
}
