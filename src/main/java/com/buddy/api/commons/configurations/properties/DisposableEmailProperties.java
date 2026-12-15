package com.buddy.api.commons.configurations.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "buddy.security.disposable-email")
public record DisposableEmailProperties(
    @DefaultValue(
        "https://raw.githubusercontent.com/disposable-email-domains/"
            + "disposable-email-domains/refs/heads/main/disposable_email_blocklist.conf"
    )
    @NotBlank
    @Pattern(regexp = "^https?://.+", message = "blocklistUrl must use http or https scheme")
    String blocklistUrl,
    @DefaultValue("true") @NotNull Boolean syncEnabled,
    @DefaultValue("3000") @NotNull @Positive Long connectTimeoutMs,
    @DefaultValue("5000") @NotNull @Positive Long readTimeoutMs,
    @DefaultValue("86400000") @NotNull @Positive Long refreshIntervalMs
) {
}
