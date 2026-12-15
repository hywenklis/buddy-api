package com.buddy.api.commons.configurations.annotations.validators;

import com.buddy.api.commons.configurations.annotations.NotDisposableEmail;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DisposableEmailValidator implements ConstraintValidator<NotDisposableEmail, String> {

    private final DisposableEmailBlocklistService blocklistService;

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return extractNormalizedDomain(value)
            .map(domain -> domainSuffixes(domain).noneMatch(blocklistService::isBlocked))
            .orElse(true);
    }

    private static Optional<String> extractNormalizedDomain(final String email) {
        return Optional.ofNullable(email)
            .map(String::trim)
            .filter(Predicate.not(String::isEmpty))
            .filter(trimmed -> {
                final int atIndex = trimmed.lastIndexOf('@');
                return atIndex > 0 && atIndex < trimmed.length() - 1;
            })
            .map(trimmed -> trimmed.substring(trimmed.lastIndexOf('@') + 1).trim())
            .map(domain -> domain.toLowerCase(Locale.ROOT).replaceAll("\\.+$", ""))
            .filter(Predicate.not(String::isEmpty));
    }

    private static Stream<String> domainSuffixes(final String domain) {
        return Stream.iterate(
            domain,
            Predicate.not(String::isEmpty),
            DisposableEmailValidator::nextParentDomain
        );
    }

    private static String nextParentDomain(final String domain) {
        final int dotIndex = domain.indexOf('.');
        return dotIndex >= 0 ? domain.substring(dotIndex + 1) : "";
    }
}
