package com.buddy.api.units.commons.configurations.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.commons.configurations.properties.BuddySecurityProperties;
import com.buddy.api.commons.configurations.security.GlobalCorsConfig;
import com.buddy.api.units.UnitTestAbstract;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

class GlobalCorsConfigTest extends UnitTestAbstract {

    private static final String KEY = "12345678901234567890123456789012";

    @Test
    @DisplayName("Should create CorsConfigurationSource when cors properties are present")
    void corsConfigurationSource_withConfiguredOrigins_shouldCreateSource() {
        final var cors = new BuddySecurityProperties.CorsProperties(
            List.of("http://localhost:3000", "https://buddyclient.vercel.app")
        );
        final var properties = new BuddySecurityProperties(KEY, "AES/GCM/NoPadding", 128, 12, cors);
        final var config = new GlobalCorsConfig(properties);

        final CorsConfiguration corsConfiguration = allPathsConfiguration(
            config.corsConfigurationSource()
        );

        assertThat(corsConfiguration.getAllowedOriginPatterns())
            .containsExactly("http://localhost:3000", "https://buddyclient.vercel.app");
        assertThat(corsConfiguration.getAllowCredentials()).isTrue();
        assertThat(corsConfiguration.getAllowedHeaders()).containsExactly(CorsConfiguration.ALL);
        assertThat(corsConfiguration.getAllowedMethods()).containsExactly(CorsConfiguration.ALL);
    }

    @Test
    @DisplayName("Should create CorsConfigurationSource when cors properties or origins are null")
    void corsConfigurationSource_withNullOrigins_shouldCreateSource() {
        final var propertiesNullCors = new BuddySecurityProperties(
            KEY, "AES/GCM/NoPadding", 128, 12, null
        );
        final var config1 = new GlobalCorsConfig(propertiesNullCors);

        assertThat(allPathsConfiguration(config1.corsConfigurationSource())
            .getAllowedOriginPatterns()).isNull();

        final var corsNullOrigins = new BuddySecurityProperties.CorsProperties(null);
        final var propertiesNullOrigins = new BuddySecurityProperties(
            KEY, "AES/GCM/NoPadding", 128, 12, corsNullOrigins
        );
        final var config2 = new GlobalCorsConfig(propertiesNullOrigins);

        assertThat(allPathsConfiguration(config2.corsConfigurationSource())
            .getAllowedOriginPatterns()).isNull();
    }

    private CorsConfiguration allPathsConfiguration(final CorsConfigurationSource source) {
        assertThat(source).isInstanceOf(UrlBasedCorsConfigurationSource.class);
        return ((UrlBasedCorsConfigurationSource) source).getCorsConfigurations().get("/**");
    }
}
