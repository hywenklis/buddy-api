package com.buddy.api.units.commons.configurations.annotations.validators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailBlocklistService;
import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailValidator;
import com.buddy.api.units.UnitTestAbstract;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

class DisposableEmailValidatorTest extends UnitTestAbstract {

    private static final Set<String> BLOCKED_DOMAINS = Set.of(
        "mailinator.com",
        "10minutemail.com",
        "yopmail.com"
    );

    @Mock
    private ConstraintValidatorContext context;

    @Mock
    private DisposableEmailBlocklistService blocklistService;

    private DisposableEmailValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DisposableEmailValidator(blocklistService);
    }

    @DisplayName("Should allow regular non-disposable email domains")
    @ParameterizedTest
    @ValueSource(strings = {"user@gmail.com", "test@example.com", "user@notmailinator.com"})
    void shouldAllowRegularDomains(final String email) {
        stubBlockedDomains();

        assertThat(validator.isValid(email, context)).isTrue();
    }

    @DisplayName("Should reject known disposable email domains")
    @ParameterizedTest
    @ValueSource(strings = {
        "user@mailinator.com",
        "test@10minutemail.com",
        "test@yopmail.com"
    })
    void shouldRejectDisposableDomains(final String email) {
        stubBlockedDomains();

        assertThat(validator.isValid(email, context)).isFalse();
    }

    @DisplayName("Should normalize case and surrounding whitespace when validating domain")
    @Test
    void shouldNormalizeCaseAndWhitespace() {
        stubBlockedDomains();

        assertThat(validator.isValid(" USER@MAILINATOR.COM ", context)).isFalse();
    }

    @DisplayName("Should reject subdomains of blocked disposable domains")
    @Test
    void shouldRejectSubdomainsOfBlockedDomains() {
        stubBlockedDomains();

        assertThat(validator.isValid("foo@sub.deep.mailinator.com", context)).isFalse();
    }

    @DisplayName("Should reject disposable domain with trailing dot")
    @Test
    void shouldRejectDisposableDomainWithTrailingDot() {
        stubBlockedDomains();

        assertThat(validator.isValid("user@mailinator.com.", context)).isFalse();
    }

    @DisplayName("Should return true for null, blank, or strings without at-domain")
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "invalid-email", "user@", "@mailinator.com", "user@."})
    void shouldReturnTrueForNullBlankOrMalformedWithoutAtDomain(final String email) {
        assertThat(validator.isValid(email, context)).isTrue();
        verifyNoInteractions(blocklistService);
    }

    private void stubBlockedDomains() {
        when(blocklistService.isBlocked(anyString()))
            .thenAnswer(invocation ->
                BLOCKED_DOMAINS.contains(invocation.getArgument(0, String.class))
            );
    }
}
