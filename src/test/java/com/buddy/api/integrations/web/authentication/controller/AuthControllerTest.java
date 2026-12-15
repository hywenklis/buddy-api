package com.buddy.api.integrations.web.authentication.controller;

import static com.buddy.api.builders.account.AccountBuilder.validAccountEntity;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectBadRequestFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectErrorStatusFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectManyRequestFrom;
import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.ADMIN;
import static com.buddy.api.utils.RandomEmailUtils.generateValidEmail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.iterableWithSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_PLAIN_VALUE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.builders.profile.ProfileBuilder;
import com.buddy.api.commons.configurations.properties.RateLimitProperties;
import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.domains.profile.entities.ProfileEntity;
import com.buddy.api.integrations.IntegrationTestAbstract;
import com.buddy.api.web.accounts.requests.ChangePasswordRequest;
import com.buddy.api.web.authentication.requests.AuthRequest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class AuthControllerTest extends IntegrationTestAbstract {

    private static final String WEB_ORIGIN = "http://localhost:3000";
    private static final String CHANGE_PASSWORD_URL = "/v1/accounts/password";
    private static final String SET_COOKIE = "Set-Cookie";
    private static final String SAME_SITE = "SameSite";
    private static final String STRICT = "Strict";
    private static final String REFRESH_LIMIT_MESSAGE =
        "Too many refresh attempts. Please wait a minute before trying again.";

    @Autowired
    private RateLimitProperties rateLimitProperties;

    @Autowired
    private TokenBlocklistService tokenBlocklistService;

    @Test
    @DisplayName("Should authenticate user successfully and filter out ADMIN profiles")
    void authenticate_user_success() throws Exception {
        String plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);

        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plainPassword))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var userProfile = ProfileBuilder.profileEntity()
            .account(account)
            .build();

        final var adminProfile = ProfileBuilder.profileEntity()
            .account(account)
            .profileType(ADMIN)
            .build();

        profileRepository.save(userProfile);
        profileRepository.save(adminProfile);

        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plainPassword)
            .build();

        ResultActions result = performAuthRequest(req);

        result
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.profiles.length()", equalTo(1)))
            .andExpect(
                jsonPath(
                    "$.profiles[0].profileType",
                    equalTo(userProfile.getProfileType().name()))
            )
            .andExpect(jsonPath("$.profiles[?(@.profileType=='ADMIN')]").doesNotExist());

        assertAuthSuccess(result, userProfile);
    }

    @Test
    @DisplayName("Should refresh token successfully")
    void refresh_token_success() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        String refresh = obtainRefreshToken(plain, account);
        ResultActions result = performRefreshRequest(refresh);

        assertRefreshSuccess(result, refresh);
    }

    @Test
    @DisplayName("Should authenticate uppercase login email and accept cookies on GET /v1/auth/me")
    void should_authenticate_uppercase_email_and_access_current_account() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveVerifiedAccount(plain);
        final var canonicalEmail = account.getEmail().value();
        final var uppercaseEmail = canonicalEmail.toUpperCase(Locale.ENGLISH);

        final var req = AuthRequest.builder()
            .email(uppercaseEmail)
            .password(plain)
            .build();

        final var loginResponse = performAuthRequest(req)
            .andExpect(status().isOk())
            .andExpect(cookie().exists(ACCESS_TOKEN_NAME))
            .andExpect(cookie().exists(REFRESH_TOKEN_NAME))
            .andReturn()
            .getResponse();

        final var accessCookie = Objects.requireNonNull(loginResponse.getCookie(ACCESS_TOKEN_NAME));
        final var refreshCookie = Objects.requireNonNull(
            loginResponse.getCookie(REFRESH_TOKEN_NAME)
        );

        assertThat(jwtUtil.getEmailFromToken(accessCookie.getValue())).isEqualTo(canonicalEmail);
        assertThat(jwtUtil.getEmailFromToken(refreshCookie.getValue())).isEqualTo(canonicalEmail);

        mockMvc.perform(get("/v1/auth/me")
                .header(ORIGIN, WEB_ORIGIN)
                .cookie(accessCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.email", equalTo(canonicalEmail)));
    }

    @Test
    @DisplayName("Should refresh legacy uppercase subject token and emit normalized cookies")
    void should_refresh_legacy_uppercase_subject_token_and_access_current_account()
        throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveVerifiedAccount(plain);
        final var canonicalEmail = account.getEmail().value();
        final var uppercaseEmail = canonicalEmail.toUpperCase(Locale.ENGLISH);
        final var legacyRefreshToken = jwtUtil.generateRefreshToken(
            uppercaseEmail,
            UUID.randomUUID().toString()
        );

        final var refreshResult = performRefreshRequest(legacyRefreshToken);
        assertRefreshSuccess(refreshResult, legacyRefreshToken);

        final var refreshResponse = refreshResult.andReturn().getResponse();
        final var newAccessCookie = Objects.requireNonNull(
            refreshResponse.getCookie(ACCESS_TOKEN_NAME)
        );
        final var newRefreshCookie = Objects.requireNonNull(
            refreshResponse.getCookie(REFRESH_TOKEN_NAME)
        );

        assertThat(jwtUtil.getEmailFromToken(newAccessCookie.getValue()))
            .isEqualTo(canonicalEmail);
        assertThat(jwtUtil.getEmailFromToken(newRefreshCookie.getValue()))
            .isEqualTo(canonicalEmail);

        mockMvc.perform(get("/v1/auth/me")
                .header(ORIGIN, WEB_ORIGIN)
                .cookie(newAccessCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.email", equalTo(canonicalEmail)));
    }

    @Test
    @DisplayName("Should reject refresh token with blank subject without setting cookies")
    void should_reject_refresh_token_with_blank_subject_without_setting_cookies() throws Exception {
        final var blankSubjectRefreshToken = jwtUtil.generateRefreshToken(
            "   ",
            UUID.randomUUID().toString()
        );

        final var result = performRefreshRequest(blankSubjectRefreshToken)
            .andExpect(header().doesNotExist(SET_COOKIE));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("refresh-token", "Invalid refresh token or token expired");
    }

    @Test
    @DisplayName("Should reject legacy uppercase refresh token after global user revocation")
    void should_reject_revoked_legacy_uppercase_refresh_token() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveVerifiedAccount(plain);
        final var canonicalEmail = account.getEmail().value();
        final var legacyRefreshToken = jwtUtil.generateRefreshToken(
            canonicalEmail.toUpperCase(Locale.ENGLISH),
            UUID.randomUUID().toString()
        );

        Thread.sleep(10L);
        tokenBlocklistService.revokeAllUserTokens(canonicalEmail);

        final var result = performRefreshRequest(legacyRefreshToken)
            .andExpect(header().doesNotExist(SET_COOKIE));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("refresh-token", "Invalid refresh token or token expired");
    }

    @Test
    @DisplayName("Should authenticate protected requests with the cookies set by refresh")
    void should_authenticate_with_refreshed_cookies() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var refreshResult = performRefreshRequest(obtainRefreshToken(plain, account))
            .andExpect(status().isNoContent())
            .andReturn().getResponse();
        final var accessCookie = refreshResult.getCookie(ACCESS_TOKEN_NAME);
        final var refreshCookie = refreshResult.getCookie(REFRESH_TOKEN_NAME);
        assertThat(accessCookie).isNotNull();
        assertThat(refreshCookie).isNotNull();

        final var wrongCurrentPassword = new ChangePasswordRequest(
            RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!",
            RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"
        );
        expectBadRequestFrom(mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .cookie(accessCookie, refreshCookie)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(wrongCurrentPassword))))
            .forField("currentPassword", "Invalid current password");
    }

    @Test
    @DisplayName("Should not authenticate if email is not provided")
    void should_not_authenticate_without_email() throws Exception {
        final var req = AuthRequest.builder()
            .email(null)
            .password(RandomStringUtils.secure().nextAlphanumeric(10))
            .build();

        expectBadRequestFrom(performAuthRequest(req))
            .forField(EMAIL, "Account email is mandatory");
    }

    @Test
    @DisplayName("Should not authenticate if password is not provided")
    void should_not_authenticate_without_password() throws Exception {
        final var req = AuthRequest.builder()
            .email(generateValidEmail())
            .password(null)
            .build();

        expectBadRequestFrom(performAuthRequest(req))
            .forField("password", "Account password is mandatory");
    }

    @Test
    @DisplayName("Should not authenticate with invalid credentials")
    void should_not_authenticate_with_invalid_credentials() throws Exception {
        final var account = validAccountEntity().isVerified(true).build();
        accountRepository.save(account);
        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(RandomStringUtils.secure().nextAlphanumeric(10))
            .build();

        final var result = performAuthRequest(req)
            .andExpect(cookie().doesNotExist(ACCESS_TOKEN_NAME))
            .andExpect(cookie().doesNotExist(REFRESH_TOKEN_NAME));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(
                CREDENTIALS_NAME,
                "incorrect email or password"
            );
    }

    @ParameterizedTest
    @ValueSource(strings = {TEXT_PLAIN_VALUE, "application/json;charset=ISO-8859-1"})
    @DisplayName("Should reject login whose body cannot be written without setting cookies")
    void should_reject_login_without_writable_accept_and_set_no_cookies(final String accept)
        throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();

        mockMvc.perform(post(AUTH_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .accept(accept)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
            .andExpect(status().isNotAcceptable())
            .andExpect(header().doesNotExist(SET_COOKIE));
    }

    @Test
    @DisplayName("Should not authenticate if account is blocked")
    void should_not_authenticate_if_account_is_blocked() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isBlocked(true)
            .isDeleted(false)
            .build();
        accountRepository.save(account);
        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();

        expectErrorStatusFrom(performAuthRequest(req), FORBIDDEN)
            .forField(
                EMAIL,
                "account blocked contact support"
            );
    }

    @Test
    @DisplayName("Should not authenticate if account is deleted")
    void should_not_authenticate_if_account_is_deleted() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isBlocked(false)
            .isDeleted(true)
            .build();
        accountRepository.save(account);
        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();

        expectErrorStatusFrom(performAuthRequest(req), FORBIDDEN)
            .forField(
                EMAIL,
                "account no longer active"
            );
    }

    @Test
    @DisplayName("Should authenticate even if account is not verified")
    void should_authenticate_when_account_is_not_verified() throws Exception {
        String plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);

        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plainPassword))
            .isVerified(false)
            .isBlocked(false)
            .isDeleted(false)
            .build();
        accountRepository.save(account);

        final var userProfile = ProfileBuilder.profileEntity()
            .account(account)
            .build();
        profileRepository.save(userProfile);

        final var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plainPassword)
            .build();

        ResultActions result = performAuthRequest(req);

        assertAuthSuccess(result, userProfile);
    }

    @Test
    @DisplayName("Should not authenticate with invalid email format")
    void should_not_authenticate_with_invalid_email_format() throws Exception {
        final var req = AuthRequest.builder()
            .email(RandomStringUtils.secure().nextAlphanumeric(10))
            .password(RandomStringUtils.secure().nextAlphanumeric(10))
            .build();

        expectBadRequestFrom(performAuthRequest(req))
            .forField(EMAIL, "Account email must be a valid email address");
    }

    @Test
    @DisplayName("Should not refresh when refresh token is missing")
    void should_not_refresh_without_token() throws Exception {
        expectErrorStatusFrom(performRefreshRequest(null), UNAUTHORIZED)
            .forField("refresh-token", "Refresh token is required");
    }

    @Test
    @DisplayName("Should not refresh with invalid refresh token")
    void should_not_refresh_with_invalid_token() throws Exception {
        final var result = performRefreshRequest("bad.token")
            .andExpect(cookie().doesNotExist(ACCESS_TOKEN_NAME))
            .andExpect(cookie().doesNotExist(REFRESH_TOKEN_NAME));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("refresh-token", "Invalid refresh token or token expired");
    }

    @Test
    @DisplayName("Should keep the refresh limit of each user separate from other users")
    void should_keep_refresh_limit_per_user() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var limitedAccount = saveVerifiedAccount(plain);
        final var otherAccount = saveVerifiedAccount(plain);
        var limitedRefresh = obtainRefreshToken(plain, limitedAccount);
        final var otherRefresh = obtainRefreshToken(plain, otherAccount);

        for (int attempt = 0; attempt < rateLimitProperties.maxAttempts(); attempt++) {
            limitedRefresh = Objects.requireNonNull(performRefreshRequest(limitedRefresh)
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie(REFRESH_TOKEN_NAME)).getValue();
        }

        expectManyRequestFrom(performRefreshRequest(limitedRefresh))
            .forField("rateLimit", REFRESH_LIMIT_MESSAGE);
        assertRefreshSuccess(performRefreshRequest(otherRefresh), otherRefresh);
    }

    @ParameterizedTest
    @ValueSource(strings = {"X-Refresh-Token", "Refresh-Token"})
    @DisplayName("Should keep the refresh limit per user when the token comes in a header")
    void should_keep_refresh_limit_per_user_with_header(final String header) throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        var limitedRefresh = obtainRefreshToken(plain, saveVerifiedAccount(plain));
        final var otherRefresh = obtainRefreshToken(plain, saveVerifiedAccount(plain));

        for (int attempt = 0; attempt < rateLimitProperties.maxAttempts(); attempt++) {
            limitedRefresh = Objects.requireNonNull(performHeaderRefreshRequest(header,
                    limitedRefresh)
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie(REFRESH_TOKEN_NAME)).getValue();
        }

        expectManyRequestFrom(performHeaderRefreshRequest(header, limitedRefresh))
            .forField("rateLimit", REFRESH_LIMIT_MESSAGE);
        performHeaderRefreshRequest(header, otherRefresh).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Should charge the refresh limit to the refresh token owner, not the session user")
    void should_charge_refresh_limit_to_refresh_token_owner() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var sessionAccount = saveVerifiedAccount(plain);
        final var refreshAccount = saveVerifiedAccount(plain);
        final var sessionCookie = new Cookie(ACCESS_TOKEN_NAME,
            jwtUtil.generateAccessToken(sessionAccount.getEmail().value(), List.of()));
        final var sessionRefresh = obtainRefreshToken(plain, sessionAccount);
        var otherRefresh = obtainRefreshToken(plain, refreshAccount);

        for (int attempt = 0; attempt < rateLimitProperties.maxAttempts(); attempt++) {
            otherRefresh = Objects.requireNonNull(mockMvc.perform(post(REFRESH_URL)
                    .header(ORIGIN, WEB_ORIGIN)
                    .cookie(sessionCookie, new Cookie(REFRESH_TOKEN_NAME, otherRefresh)))
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getCookie(REFRESH_TOKEN_NAME)).getValue();
        }

        assertRefreshSuccess(performRefreshRequest(sessionRefresh), sessionRefresh);
    }

    @Test
    @DisplayName("Should not let refresh attempts without a session limit signed-in users")
    void should_not_limit_users_by_anonymous_refresh_attempts() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var refresh = obtainRefreshToken(plain, saveVerifiedAccount(plain));

        for (int attempt = 0; attempt < rateLimitProperties.maxAttempts(); attempt++) {
            performRefreshRequest(null).andExpect(status().isUnauthorized());
        }

        expectManyRequestFrom(performRefreshRequest(null))
            .forField("rateLimit", REFRESH_LIMIT_MESSAGE);
        assertRefreshSuccess(performRefreshRequest(refresh), refresh);
    }

    @Test
    @DisplayName("Should not authenticate when email exceeds maximum length")
    void should_not_authenticate_with_email_too_long() throws Exception {
        String longEmail = "a".repeat(60) + "@" + "b".repeat(40) + ".com";
        final var req = AuthRequest.builder()
            .email(longEmail)
            .password(RandomStringUtils.secure().nextAlphanumeric(10))
            .build();

        expectBadRequestFrom(performAuthRequest(req))
            .forFieldContains(EMAIL, "Account email must be at most 100 characters");
    }

    private AccountEntity saveVerifiedAccount(final String plain) {
        return accountRepository.save(validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build());
    }

    private ResultActions performAuthRequest(final AuthRequest req) throws Exception {
        return mockMvc.perform(post(AUTH_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .contentType(APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(req)));
    }

    private String obtainRefreshToken(final String plain, final AccountEntity account)
        throws Exception {
        var req = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();
        var authResult = performAuthRequest(req)
            .andReturn().getResponse();
        return Objects.requireNonNull(authResult.getCookie(REFRESH_TOKEN_NAME)).getValue();
    }

    private ResultActions performHeaderRefreshRequest(final String header,
                                                      final String refreshToken)
        throws Exception {
        return mockMvc.perform(post(REFRESH_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .header(header, refreshToken));
    }

    private ResultActions performRefreshRequest(final String refreshToken) throws Exception {
        var builder = post(REFRESH_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .contentType(APPLICATION_JSON);
        if (refreshToken != null) {
            builder.cookie(new Cookie(REFRESH_TOKEN_NAME, refreshToken));
        }
        return mockMvc.perform(builder);
    }

    private void assertAuthSuccess(
        final ResultActions result,
        final ProfileEntity profile
    ) throws Exception {
        result.andExpect(status().isOk())
            .andExpect(header().string("Content-Type", "application/json"))
            .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("X-XSS-Protection", "0"))
            .andExpect(
                header()
                    .string("Cache-Control",
                        "no-cache, no-store, max-age=0, must-revalidate"
                    )
            )
            .andExpect(header().string("Pragma", "no-cache"))
            .andExpect(header().string("Expires", "0"))
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(cookie().exists(ACCESS_TOKEN_NAME))
            .andExpect(cookie().value(ACCESS_TOKEN_NAME, notNullValue()))
            .andExpect(cookie().maxAge(ACCESS_TOKEN_NAME, 900))
            .andExpect(cookie().path(ACCESS_TOKEN_NAME, "/"))
            .andExpect(cookie().secure(ACCESS_TOKEN_NAME, true))
            .andExpect(cookie().httpOnly(ACCESS_TOKEN_NAME, true))
            .andExpect(cookie().attribute(ACCESS_TOKEN_NAME, SAME_SITE, STRICT))
            .andExpect(cookie().exists(REFRESH_TOKEN_NAME))
            .andExpect(cookie().value(REFRESH_TOKEN_NAME, notNullValue()))
            .andExpect(cookie().maxAge(REFRESH_TOKEN_NAME, 86400))
            .andExpect(cookie().path(REFRESH_TOKEN_NAME, "/"))
            .andExpect(cookie().secure(REFRESH_TOKEN_NAME, true))
            .andExpect(cookie().httpOnly(REFRESH_TOKEN_NAME, true))
            .andExpect(cookie().attribute(REFRESH_TOKEN_NAME, SAME_SITE, STRICT))
            .andExpect(header().stringValues(SET_COOKIE, iterableWithSize(2)))
            .andExpect(jsonPath("$.length()", equalTo(1)))
            .andExpect(jsonPath("$.accessToken").doesNotExist())
            .andExpect(jsonPath("$.refreshToken").doesNotExist())
            .andExpect(jsonPath("$.profiles[0].name", equalTo(profile.getName())))
            .andExpect(
                jsonPath(
                    "$.profiles[0].profileType",
                    equalTo(profile.getProfileType().name()))
            );
    }

    private void assertRefreshSuccess(
        final ResultActions result,
        final String refreshToken
    ) throws Exception {
        result.andExpect(status().isNoContent())
            .andExpect(content().string(""))
            .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
            .andExpect(cookie().exists(ACCESS_TOKEN_NAME))
            .andExpect(cookie().value(ACCESS_TOKEN_NAME, notNullValue()))
            .andExpect(cookie().maxAge(ACCESS_TOKEN_NAME, 900))
            .andExpect(cookie().path(ACCESS_TOKEN_NAME, "/"))
            .andExpect(cookie().secure(ACCESS_TOKEN_NAME, true))
            .andExpect(cookie().httpOnly(ACCESS_TOKEN_NAME, true))
            .andExpect(cookie().attribute(ACCESS_TOKEN_NAME, SAME_SITE, STRICT))
            .andExpect(cookie().exists(REFRESH_TOKEN_NAME))
            .andExpect(cookie().value(REFRESH_TOKEN_NAME, not(equalTo(refreshToken))))
            .andExpect(cookie().maxAge(REFRESH_TOKEN_NAME, 86400))
            .andExpect(cookie().path(REFRESH_TOKEN_NAME, "/"))
            .andExpect(cookie().secure(REFRESH_TOKEN_NAME, true))
            .andExpect(cookie().httpOnly(REFRESH_TOKEN_NAME, true))
            .andExpect(cookie().attribute(REFRESH_TOKEN_NAME, SAME_SITE, STRICT))
            .andExpect(header().stringValues(SET_COOKIE, iterableWithSize(2)));
    }

    @Test
    @DisplayName("Should logout successfully")
    void logout_success() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity().password(passwordEncoder.encode(plain))
            .isVerified(true).build();
        accountRepository.save(account);

        var req = AuthRequest.builder().email(account.getEmail().value()).password(plain).build();
        var authResult = performAuthRequest(req).andReturn().getResponse();
        String token = Objects.requireNonNull(authResult.getCookie(ACCESS_TOKEN_NAME)).getValue();
        String refreshToken =
            Objects.requireNonNull(authResult.getCookie(REFRESH_TOKEN_NAME)).getValue();

        mockMvc.perform(post("/v1/auth/logout")
                .header(ORIGIN, WEB_ORIGIN)
                .header("Authorization", "Bearer " + token)
                .cookie(new Cookie(REFRESH_TOKEN_NAME, refreshToken)))
            .andExpect(status().isNoContent())
            .andExpect(cookie().maxAge(ACCESS_TOKEN_NAME, 0))
            .andExpect(cookie().maxAge(REFRESH_TOKEN_NAME, 0));
    }

    @Test
    @DisplayName("Should reject refresh after logout - security validation")
    void should_block_refresh_token_after_logout() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var authRequest = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();
        final var authResult = performAuthRequest(authRequest).andReturn().getResponse();
        String accessToken = Objects.requireNonNull(authResult.getCookie(ACCESS_TOKEN_NAME))
            .getValue();
        String refreshToken = Objects.requireNonNull(authResult.getCookie(REFRESH_TOKEN_NAME))
            .getValue();

        mockMvc.perform(post("/v1/auth/logout")
                .header(ORIGIN, WEB_ORIGIN)
                .header("Authorization", "Bearer " + accessToken)
                .cookie(new Cookie(REFRESH_TOKEN_NAME, refreshToken)))
            .andExpect(status().isNoContent());

        expectErrorStatusFrom(
            performRefreshRequest(refreshToken),
            UNAUTHORIZED)
            .forField("refresh-token", "Invalid refresh token or token expired");
    }

    @Test
    @DisplayName("Should logout successfully using mobile X-Refresh-Token header")
    void logout_success_with_mobile_header() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var authRequest = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();
        final var authResult = performAuthRequest(authRequest).andReturn().getResponse();
        final var accessToken = Objects.requireNonNull(authResult.getCookie(ACCESS_TOKEN_NAME))
            .getValue();
        final var refreshToken = Objects.requireNonNull(authResult.getCookie(REFRESH_TOKEN_NAME))
            .getValue();

        mockMvc.perform(post("/v1/auth/logout")
                .header(ORIGIN, WEB_ORIGIN)
                .header("Authorization", "Bearer " + accessToken)
                .header("X-Refresh-Token", refreshToken))
            .andExpect(status().isNoContent());

        expectErrorStatusFrom(
            performRefreshRequest(refreshToken),
            UNAUTHORIZED)
            .forField("refresh-token", "Invalid refresh token or token expired");
    }

    @Test
    @DisplayName("Should return 401 when access token is missing on logout")
    void logout_should_fail_when_access_token_is_missing() throws Exception {
        final var result = mockMvc.perform(post("/v1/auth/logout")
            .header(ORIGIN, WEB_ORIGIN)
            .cookie(new Cookie(REFRESH_TOKEN_NAME, "dummy.refresh.token")));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("access-token", "Access token is required");
    }

    @Test
    @DisplayName("Should return 401 when refresh token is missing on logout")
    void logout_should_fail_when_refresh_token_is_missing() throws Exception {
        final var result = mockMvc.perform(post("/v1/auth/logout")
            .header(ORIGIN, WEB_ORIGIN)
            .header("Authorization", "Bearer valid.access.token"));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("refresh-token", "Refresh token is required");
    }

    @Test
    @DisplayName("Should return 401 when token format is invalid on logout")
    void logout_should_fail_when_token_is_invalid() throws Exception {
        final var result = mockMvc.perform(post("/v1/auth/logout")
            .header(ORIGIN, WEB_ORIGIN)
            .header("Authorization", "Bearer invalid.malformed.token")
            .cookie(new Cookie(REFRESH_TOKEN_NAME, "another.bad.token")));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("token", "Invalid token format");
    }

    @Test
    @DisplayName("Should return 401 when access token is paired with invalid refresh token")
    void logout_should_fail_when_refresh_token_format_is_invalid() throws Exception {
        final var plain = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plain))
            .isVerified(true)
            .build();
        accountRepository.save(account);

        final var authRequest = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plain)
            .build();
        final var authResult = performAuthRequest(authRequest).andReturn().getResponse();
        final var accessToken = Objects.requireNonNull(authResult.getCookie(ACCESS_TOKEN_NAME))
            .getValue();

        final var result = mockMvc.perform(post("/v1/auth/logout")
            .header(ORIGIN, WEB_ORIGIN)
            .header("Authorization", "Bearer " + accessToken)
            .cookie(new Cookie(REFRESH_TOKEN_NAME, "invalid.malformed.refresh.token")));

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField("token", "Invalid token format");
    }
}
