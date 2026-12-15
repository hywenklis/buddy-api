package com.buddy.api.commons.configurations.properties;

import feign.Logger;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "buddy.feign")
public record FeignProperties(
    @DefaultValue("5000") @NotNull @Positive Long connectTimeoutMs,
    @DefaultValue("10000") @NotNull @Positive Long readTimeoutMs,
    @DefaultValue("false") @NotNull Boolean followRedirects,
    @DefaultValue("BASIC") @NotNull Logger.Level loggerLevel
) {
}
