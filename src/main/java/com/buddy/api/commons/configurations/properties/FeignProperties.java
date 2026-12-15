package com.buddy.api.commons.configurations.properties;

import feign.Logger;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "buddy.feign")
public record FeignProperties(
    Long connectTimeoutMs,
    Long readTimeoutMs,
    Boolean followRedirects,
    Logger.Level loggerLevel
) {
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 5000L;
    private static final long DEFAULT_READ_TIMEOUT_MS = 10000L;
    private static final long ZERO_TIMEOUT_MS = 0L;

    public FeignProperties {
        if (connectTimeoutMs == null) {
            connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;
        } else if (connectTimeoutMs <= ZERO_TIMEOUT_MS) {
            throw new IllegalArgumentException("connectTimeoutMs must be greater than 0");
        }
        if (readTimeoutMs == null) {
            readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;
        } else if (readTimeoutMs <= ZERO_TIMEOUT_MS) {
            throw new IllegalArgumentException("readTimeoutMs must be greater than 0");
        }
        if (followRedirects == null) {
            followRedirects = Boolean.FALSE;
        }
        if (loggerLevel == null) {
            loggerLevel = Logger.Level.BASIC;
        }
    }
}
