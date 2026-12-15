package com.buddy.api.commons.configurations.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "buddy.security.disposable-email")
public record DisposableEmailProperties(String blocklistPath) {

    private static final String DEFAULT_BLOCKLIST_PATH =
        "classpath:disposable-email-domains.txt";

    public DisposableEmailProperties {
        if (blocklistPath == null || blocklistPath.isBlank()) {
            blocklistPath = DEFAULT_BLOCKLIST_PATH;
        }
    }
}
