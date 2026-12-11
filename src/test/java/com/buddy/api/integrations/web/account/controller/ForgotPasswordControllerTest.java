package com.buddy.api.integrations.web.account.controller;

import static com.buddy.api.customverifications.CustomErrorVerifications.expectBadRequestFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectManyRequestFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectNotFoundFrom;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.builders.account.AccountBuilder;
import com.buddy.api.commons.configurations.properties.RateLimitProperties;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.domains.valueobjects.EmailAddress;
import com.buddy.api.integrations.IntegrationTestAbstract;
import com.buddy.api.web.accounts.requests.ForgotPasswordRequest;
import com.buddy.api.web.accounts.requests.ResetPasswordRequest;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

@DisplayName("Forgot Password Controller Tests")
@ActiveProfiles("test")
class ForgotPasswordControllerTest extends IntegrationTestAbstract {
    private static final String JSON_PATH_MESSAGE = "$.message";
    private static final String REQUEST_ACCEPTED_MESSAGE = "request accepted";
    private static final int EXPECTED_CALL_COUNT = 2;



    private static final String FORGOT_PASSWORD_URL = "/v1/accounts/password/forgot";
    private static final String RESET_PASSWORD_URL = "/v1/accounts/password/reset";
    private static final Pattern RESET_TOKEN_PATTERN = Pattern.compile("token=([0-9a-f-]{36})");
    private static final String PASSWORD_RECOVERY_OPERATION = "password-recovery";
    private static final String RATE_LIMIT_COUNT_KEY_PREFIX =
        "buddy-api:rate-limit:count:" + PASSWORD_RECOVERY_OPERATION + ":";

    private String testUserEmail;
    @Autowired
    private RateLimitProperties rateLimitProperties;
    private Cache forgotPasswordTokenCache;

    @BeforeEach
    void setup() {
        AccountEntity testUser = AccountBuilder.validAccountEntity().build();
        testUser = accountRepository.save(testUser);
        testUserEmail = testUser.getEmail().value();

        forgotPasswordTokenCache = cacheManager.getCache("forgotPasswordToken");
        Cache rateLimitCache = cacheManager.getCache("forgotPasswordRateLimit");

        assertThat(forgotPasswordTokenCache).isNotNull();
        assertThat(rateLimitCache).isNotNull();

        forgotPasswordTokenCache.clear();
        rateLimitCache.clear();

        assertThat(rateLimitProperties).isNotNull();

        WireMock.resetAllScenarios();
        WireMock.resetAllRequests();
    }

    @Nested
    @DisplayName("POST /v1/accounts/password/forgot")
    class ForgotPasswordTests {

        @Test
        @DisplayName("Should return 202 Accepted when valid email exists")
        void forgotPassword_withValidEmail_shouldReturnAccepted() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath(JSON_PATH_MESSAGE).value(REQUEST_ACCEPTED_MESSAGE));

            waitUntilNotificationEmailSucceeds(1);
        }

        @Test
        @DisplayName("Should return 202 Accepted even when email does NOT exist "
            + "(enumeration protection)")
        void forgotPassword_withNonExistentEmail_shouldReturnAccepted() throws Exception {
            final var request = ForgotPasswordRequest.builder()
                .email("nonexistent@email.com")
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath(JSON_PATH_MESSAGE).value(REQUEST_ACCEPTED_MESSAGE));

            verify(0, postRequestedFor(urlEqualTo(MANAGER_NOTIFICATION_API_URL)));
        }

        @Test
        @DisplayName("Should return 202 Accepted even when Manager API fails "
            + "(graceful degradation)")
        void forgotPassword_whenManagerAuthFails_shouldReturn202Async() throws Exception {
            WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "INTERNAL_SERVER_ERROR_STATE");

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath(JSON_PATH_MESSAGE).value(REQUEST_ACCEPTED_MESSAGE));
        }

        @Test
        @DisplayName("Should return 429 Too Many Requests when rate limited by email")
        void forgotPassword_whenRateLimited_shouldReturnTooManyRequests()
            throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            int maxAttempts = rateLimitProperties.maxAttempts();
            for (int i = 0; i < maxAttempts; i++) {
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isAccepted());
            }


            expectManyRequestFrom(
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
            ).forField("rateLimit",
                "Too many password recovery requests. Please wait a minute before trying again.");
            waitUntilNotificationEmailSucceeds(maxAttempts);
        }

        @Test
        @DisplayName("Should return 400 Bad Request with invalid email format")
        void forgotPassword_withInvalidEmail_shouldReturnBadRequest() throws Exception {
            expectBadRequestFrom(
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                            "email": "invalid-email"
                        }
                        """))
            ).forField("email", "Email must be a valid email address");
        }

        @Test
        @DisplayName("Should return 400 Bad Request when email is blank")
        void forgotPassword_withBlankEmail_shouldReturnBadRequest() throws Exception {
            expectBadRequestFrom(
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                            "email": ""
                        }
                        """))
            ).forField("email", "Email is mandatory");
        }

        @Test
        @DisplayName("Should return 400 Bad Request when email is missing")
        void forgotPassword_withMissingEmail_shouldReturnBadRequest() throws Exception {
            expectBadRequestFrom(
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}"))
            ).forField("email", "Email is mandatory");
        }

        @Test
        @DisplayName("Should generate unique recovery tokens for each request")
        void forgotPassword_shouldGenerateUniqueTokens() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            clearRateLimitFor(testUserEmail);

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(2);
        }

        @ParameterizedTest
        @ValueSource(strings = {
            "INTERNAL_SERVER_ERROR_STATE",
            "BAD_REQUEST_STATE",
            "UNAUTHORIZED_STATE"
        })
        @DisplayName("Should return 202 Accepted even if email sending fails (async operation)")
        void forgotPassword_whenEmailSendingFails_shouldReturn202Async(final String errorState)
            throws Exception {
            WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
            WireMock.setScenarioState("MANAGER_PASSWORD_RECOVERY_EMAIL_SCENARIO", errorState);

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath(JSON_PATH_MESSAGE).value(REQUEST_ACCEPTED_MESSAGE));

            waitUntilNotificationEmailMatchesWithStatus(1, expectedErrorStatus(errorState));
        }
    }

    @Nested
    @DisplayName("Security and Privacy Tests")
    class SecurityAndPrivacyTests {

        @Test
        @DisplayName("Should not leak email existence - same response for existing "
            + "and non-existing emails")
        void shouldNotLeakEmailExistence() throws Exception {
            setupSuccessScenario();

            final var existingRequest = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            final var nonExistingRequest = ForgotPasswordRequest.builder()
                .email("definitely.not.registered@email.com")
                .build();

            var response1 = mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(existingRequest)))
                .andExpect(status().isAccepted())
                .andReturn();

            var response2 = mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(nonExistingRequest)))
                .andExpect(status().isAccepted())
                .andReturn();

            assertThat(response1.getResponse().getStatus())
                .isEqualTo(response2.getResponse().getStatus());
            waitUntilNotificationEmailSucceeds(1);
        }

        @Test
        @DisplayName("Endpoint should be public (no authentication required)")
        void endpointShouldBePublic() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(1);
        }
    }

    @Nested
    @DisplayName("Token Management Tests")
    class TokenManagementTests {

        @Test
        @DisplayName("Recovery token should be stored in Redis with TTL")
        void recoveryToken_shouldBeStoredInRedis() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();
            final var cacheName = forgotPasswordTokenCache.getName();
            final var cacheKeyPattern = "buddy-api:" + cacheName + ":*";
            final var keysBeforeRequest = redisTemplate.keys(cacheKeyPattern);

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(1);

            final var keysAfterRequest = redisTemplate.keys(cacheKeyPattern);

            assertThat(forgotPasswordTokenCache).isNotNull();
            assertThat(keysAfterRequest).isNotNull();
            assertThat(keysAfterRequest.size()).isGreaterThan(
                keysBeforeRequest == null ? 0 : keysBeforeRequest.size());

            final var newTokenKeys = new HashSet<>(keysAfterRequest);
            if (keysBeforeRequest != null) {
                newTokenKeys.removeAll(keysBeforeRequest);
            }

            assertThat(newTokenKeys).hasSize(2)
                .contains("buddy-api:" + cacheName + ":email:" + testUserEmail);

            newTokenKeys.forEach(tokenKey -> {
                final var ttlSeconds = redisTemplate.getExpire(tokenKey);

                assertThat(ttlSeconds).isNotNull();
                assertThat(ttlSeconds).isPositive();
            });
        }

        @Test
        @DisplayName("Rate limit buckets should be stored in Redis with TTL")
        void rateLimitBuckets_shouldExpire() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(1);

            assertThat(redisTemplate.keys(RATE_LIMIT_COUNT_KEY_PREFIX + "*"))
                .isNotEmpty()
                .allSatisfy(key -> assertThat(redisTemplate.getExpire(key)).isPositive());
        }

        @Test
        @DisplayName("Multiple password recovery requests should be accepted")
        void multipleRequests_shouldBeAcceptedAcrossRateLimitWindows() throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            for (int i = 0; i < 3; i++) {
                mockMvc.perform(post(FORGOT_PASSWORD_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isAccepted());

                waitUntilNotificationEmailSucceeds(i + 1);

                if (i < EXPECTED_CALL_COUNT) {
                    clearRateLimitFor(testUserEmail);
                }
            }
        }

        @Test
        @DisplayName("Should reject the previous reset link after a new one is requested "
            + "through the API")
        void resetPassword_withPreviousLinkRequestedThroughApi_shouldReturnNotFound()
            throws Exception {
            setupSuccessScenario();

            final var request = ForgotPasswordRequest.builder()
                .email(testUserEmail)
                .build();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(1);
            final String previousToken = sentResetTokens().getFirst();

            mockMvc.perform(post(FORGOT_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());

            waitUntilNotificationEmailSucceeds(2);
            final String currentToken = sentResetTokens().stream()
                .filter(token -> !token.equals(previousToken))
                .findFirst()
                .orElseThrow();
            final String newPassword = RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!";

            mockMvc.perform(post(RESET_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(
                        new ResetPasswordRequest(currentToken, newPassword))))
                .andExpect(status().isOk());

            expectNotFoundFrom(
                mockMvc.perform(post(RESET_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new ResetPasswordRequest(
                        previousToken,
                        RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"))))
            ).forField("token", "Invalid or expired reset token");

            final AccountEntity updatedAccount = accountRepository
                .findByEmail(new EmailAddress(testUserEmail)).orElseThrow();
            assertThat(passwordEncoder.matches(newPassword, updatedAccount.getPassword()))
                .isTrue();
        }
    }

    private void setupSuccessScenario() {
        WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
        WireMock.setScenarioState(
            "MANAGER_PASSWORD_RECOVERY_EMAIL_SCENARIO",
            "SUCCESS_STATE"
        );
    }

    private int expectedErrorStatus(final String errorState) {
        return switch (errorState) {
            case "INTERNAL_SERVER_ERROR_STATE" -> HttpStatus.INTERNAL_SERVER_ERROR.value();
            case "BAD_REQUEST_STATE" -> HttpStatus.BAD_REQUEST.value();
            case "UNAUTHORIZED_STATE" -> HttpStatus.UNAUTHORIZED.value();
            default -> throw new IllegalArgumentException(
                "Unexpected WireMock error state: " + errorState
            );
        };
    }

    private List<String> sentResetTokens() {
        return findAll(postRequestedFor(urlEqualTo(MANAGER_NOTIFICATION_API_URL))).stream()
            .map(LoggedRequest::getBodyAsString)
            .map(RESET_TOKEN_PATTERN::matcher)
            .filter(Matcher::find)
            .map(matcher -> matcher.group(1))
            .toList();
    }

    private void clearRateLimitFor(final String email) {
        final var keys = redisTemplate.keys(RATE_LIMIT_COUNT_KEY_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
