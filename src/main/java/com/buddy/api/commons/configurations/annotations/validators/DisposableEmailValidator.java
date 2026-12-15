package com.buddy.api.commons.configurations.annotations.validators;

import com.buddy.api.commons.configurations.annotations.NotDisposableEmail;
import com.buddy.api.commons.configurations.properties.DisposableEmailProperties;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

@Component
public class DisposableEmailValidator implements ConstraintValidator<NotDisposableEmail, String> {

    private final Set<String> blockedDomains;

    public DisposableEmailValidator(
        final DisposableEmailProperties properties,
        final ResourceLoader resourceLoader
    ) {
        this.blockedDomains = loadBlockedDomains(properties.blocklistPath(), resourceLoader);
    }

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        int atIndex = value.lastIndexOf('@');
        if (atIndex <= 0 || atIndex == value.length() - 1) {
            return true;
        }
        String domain = value.substring(atIndex + 1).trim().toLowerCase(Locale.ROOT);
        while (domain.endsWith(".")) {
            domain = domain.substring(0, domain.length() - 1);
        }
        if (domain.isEmpty()) {
            return true;
        }
        return !isBlockedDomain(domain);
    }

    private boolean isBlockedDomain(final String domain) {
        String candidate = domain;
        while (!candidate.isEmpty()) {
            if (blockedDomains.contains(candidate)) {
                return true;
            }
            int dotIndex = candidate.indexOf('.');
            if (dotIndex < 0) {
                break;
            }
            candidate = candidate.substring(dotIndex + 1);
        }
        return false;
    }

    private static Set<String> loadBlockedDomains(
        final String blocklistPath,
        final ResourceLoader resourceLoader
    ) {
        Resource resource = resourceLoader.getResource(blocklistPath);
        if (!resource.exists()) {
            throw new IllegalStateException(
                "Disposable email domain blocklist not found: " + blocklistPath
            );
        }
        try (var reader = new BufferedReader(
            new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)
        )) {
            Set<String> domains = reader.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .map(line -> line.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
            return Set.copyOf(domains);
        } catch (IOException exception) {
            throw new IllegalStateException(
                "Failed to load disposable email domain blocklist: " + blocklistPath,
                exception
            );
        }
    }
}
