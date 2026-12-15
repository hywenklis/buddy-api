package com.buddy.api.units.commons.configurations.annotations.validators;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.buddy.api.commons.configurations.annotations.validators.DisposableEmailValidator;
import com.buddy.api.commons.configurations.properties.DisposableEmailProperties;
import com.buddy.api.units.UnitTestAbstract;
import jakarta.validation.ConstraintValidatorContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.DefaultResourceLoader;

class DisposableEmailValidatorTest extends UnitTestAbstract {

    @Mock
    private ConstraintValidatorContext context;

    private DisposableEmailValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DisposableEmailValidator(
            new DisposableEmailProperties(null),
            new DefaultResourceLoader()
        );
    }

    @DisplayName("Should allow regular non-disposable email domains")
    @ParameterizedTest
    @ValueSource(strings = {"user@gmail.com", "test@example.com"})
    void shouldAllowRegularDomains(final String email) {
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
        assertThat(validator.isValid(email, context)).isFalse();
    }

    @DisplayName("Should normalize case and surrounding whitespace when validating domain")
    @Test
    void shouldNormalizeCaseAndWhitespace() {
        assertThat(validator.isValid(" USER@MAILINATOR.COM ", context)).isFalse();
    }

    @DisplayName("Should reject subdomains of blocked disposable domains")
    @Test
    void shouldRejectSubdomainsOfBlockedDomains() {
        assertThat(validator.isValid("foo@sub.mailinator.com", context)).isFalse();
    }

    @DisplayName("Should reject disposable domain with trailing dot")
    @Test
    void shouldRejectDisposableDomainWithTrailingDot() {
        assertThat(validator.isValid("user@mailinator.com.", context)).isFalse();
    }

    @DisplayName("Should return true for null, blank, or strings without at-domain")
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "invalid-email", "user@", "@mailinator.com", "user@."})
    void shouldReturnTrueForNullBlankOrMalformedWithoutAtDomain(final String email) {
        assertThat(validator.isValid(email, context)).isTrue();
    }

    @DisplayName("Should load external custom blocklist ignoring comments and blank lines")
    @Test
    void shouldLoadCustomBlocklistPath(@TempDir final Path tempDir) throws IOException {
        Path customList = tempDir.resolve("custom-disposable-domains.txt");
        Files.writeString(
            customList,
            "# Custom disposable domains\n\n  CustomTemp.ORG  \n",
            StandardCharsets.UTF_8
        );

        var customValidator = new DisposableEmailValidator(
            new DisposableEmailProperties(customList.toUri().toString()),
            new DefaultResourceLoader()
        );

        assertThat(customValidator.isValid("user@customtemp.org", context)).isFalse();
        assertThat(customValidator.isValid("user@mailinator.com", context)).isTrue();
    }

    @DisplayName("Should fail fast with IllegalStateException when blocklist resource is missing")
    @Test
    void shouldFailFastWhenBlocklistResourceIsMissing() {
        var properties = new DisposableEmailProperties("classpath:non-existent-domains.txt");
        var resourceLoader = new DefaultResourceLoader();

        assertThatThrownBy(() -> new DisposableEmailValidator(properties, resourceLoader))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("non-existent-domains.txt");
    }

    @DisplayName("Should bind default blocklist path when disposable-email property is omitted")
    @Test
    void shouldBindDefaultBlocklistPathWhenOmitted() {
        final var contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesBindingConfig.class);

        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(DisposableEmailProperties.class);
            assertThat(context.getBean(DisposableEmailProperties.class).blocklistPath())
                .isEqualTo("classpath:disposable-email-domains.txt");
        });
    }

    @Configuration
    @EnableConfigurationProperties(DisposableEmailProperties.class)
    static class PropertiesBindingConfig {
    }
}
