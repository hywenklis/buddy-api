package com.buddy.api.integrations.clients.configs;

import com.buddy.api.commons.configurations.properties.FeignProperties;
import com.buddy.api.integrations.clients.configs.error.CustomErrorDecoder;
import feign.Logger;
import feign.Request;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import java.time.Duration;
import org.springframework.context.annotation.Bean;

public class FeignConfig {

    @Bean
    public Request.Options feignRequestOptions(final FeignProperties properties) {
        return new Request.Options(
            Duration.ofMillis(properties.connectTimeoutMs()),
            Duration.ofMillis(properties.readTimeoutMs()),
            properties.followRedirects()
        );
    }

    @Bean
    public Logger.Level feignLoggerLevel(final FeignProperties properties) {
        return properties.loggerLevel();
    }

    @Bean
    public Retryer feignRetryer() {
        return Retryer.NEVER_RETRY;
    }

    @Bean
    public ErrorDecoder customErrorDecoder() {
        return new CustomErrorDecoder();
    }
}
