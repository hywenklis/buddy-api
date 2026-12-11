package com.buddy.api.integrations.web.authentication.controller;

import static com.buddy.api.builders.account.AccountBuilder.validAccountEntity;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectErrorStatusFrom;
import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.ADMIN;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.builders.profile.ProfileBuilder;
import com.buddy.api.commons.configurations.properties.AuthProperties;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.integrations.IntegrationTestAbstract;
import com.buddy.api.web.accounts.requests.ChangePasswordRequest;
import com.buddy.api.web.authentication.requests.AuthRequest;
import com.github.tomakehurst.wiremock.client.WireMock;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

@DisplayName("GET /v1/auth/me")
class CurrentAccountControllerTest extends IntegrationTestAbstract {

    private static final String CURRENT_ACCOUNT_URL = "/v1/auth/me";
    private static final String LOGOUT_URL = "/v1/auth/logout";
    private static final String CHANGE_PASSWORD_URL = "/v1/accounts/password";
    private static final String WEB_ORIGIN = "http://localhost:3000";
    private static final String ACCESS_TOKEN_FIELD = "access-token";
    private static final String UNAUTHORIZED_MESSAGE =
        "Access token is missing, invalid or expired";

    @Autowired
    private AuthProperties authProperties;

    @Test
    @DisplayName("Should return the account of the access token cookie "
        + "without deleted and ADMIN profiles")
    void should_return_current_account_from_access_token_cookie() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);

        final var userProfile = ProfileBuilder.profileEntity()
            .account(account)
            .build();
        final var adminProfile = ProfileBuilder.profileEntity()
            .account(account)
            .profileType(ADMIN)
            .build();
        final var deletedProfile = ProfileBuilder.profileEntity()
            .account(account)
            .isDeleted(true)
            .build();
        profileRepository.save(userProfile);
        profileRepository.save(adminProfile);
        profileRepository.save(deletedProfile);

        final var accessToken = accessTokenFrom(login(account, plainPassword));

        performCurrentAccountRequest(new Cookie(ACCESS_TOKEN_NAME, accessToken))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.email", equalTo(account.getEmail().value())))
            .andExpect(jsonPath("$.isVerified", equalTo(true)))
            .andExpect(jsonPath("$.profiles.length()", equalTo(1)))
            .andExpect(jsonPath("$.profiles[0].name", equalTo(userProfile.getName())))
            .andExpect(
                jsonPath("$.profiles[0].description", equalTo(userProfile.getDescription()))
            )
            .andExpect(
                jsonPath(
                    "$.profiles[0].profileType",
                    equalTo(userProfile.getProfileType().name()))
            );
    }

    @Test
    @DisplayName("Should return the account of the Authorization bearer token without a cookie")
    void should_return_current_account_from_bearer_token() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);
        final var accessToken = accessTokenFrom(login(account, plainPassword));

        mockMvc.perform(get(CURRENT_ACCOUNT_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .header(AUTHORIZATION, BEARER + accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.email", equalTo(account.getEmail().value())));
    }

    @Test
    @DisplayName("Should return isVerified false for an unverified account")
    void should_return_is_verified_false_for_unverified_account() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword, false);
        final var accessToken = accessTokenFrom(login(account, plainPassword));

        performCurrentAccountRequest(new Cookie(ACCESS_TOKEN_NAME, accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.isVerified", equalTo(false)));
    }

    @Test
    @DisplayName("Should ignore request parameters that claim another account")
    void should_ignore_request_parameters_claiming_another_account() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);
        final var otherAccount = saveAccount(RandomStringUtils.secure().nextAlphanumeric(10));

        final var accessToken = accessTokenFrom(login(account, plainPassword));

        mockMvc.perform(get(CURRENT_ACCOUNT_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .param("accountId", otherAccount.getAccountId().toString())
                .param(EMAIL, otherAccount.getEmail().value())
                .cookie(new Cookie(ACCESS_TOKEN_NAME, accessToken)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accountId", equalTo(account.getAccountId().toString())))
            .andExpect(jsonPath("$.email", equalTo(account.getEmail().value())));
    }

    @Test
    @DisplayName("Should return 401 with CORS headers when access token cookie is missing")
    void should_return_unauthorized_when_access_token_is_missing() throws Exception {
        final var result = performCurrentAccountRequest(null);

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE)
            .withTotalErrors(1);
        result
            .andExpect(header().string("WWW-Authenticate", "Bearer"))
            .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
            .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    @Test
    @DisplayName("Should return 401 when access token cookie is invalid")
    void should_return_unauthorized_when_access_token_is_invalid() throws Exception {
        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, "invalid.malformed.token")
        );

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE);
    }

    @Test
    @DisplayName("Should return 401 when access token was revoked by logout")
    void should_return_unauthorized_after_logout() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);

        final var loginResponse = login(account, plainPassword);
        final var accessToken = accessTokenFrom(loginResponse);
        final var refreshToken =
            Objects.requireNonNull(loginResponse.getCookie(REFRESH_TOKEN_NAME)).getValue();

        mockMvc.perform(post(LOGOUT_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .cookie(
                    new Cookie(ACCESS_TOKEN_NAME, accessToken),
                    new Cookie(REFRESH_TOKEN_NAME, refreshToken)))
            .andExpect(status().isNoContent());

        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, accessToken)
        );

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE);
    }

    @Test
    @DisplayName("Should return 401 when access token is expired")
    void should_return_unauthorized_when_access_token_is_expired() throws Exception {
        final var account = saveAccount(RandomStringUtils.secure().nextAlphanumeric(10));
        final var issuedAt = Instant.now().minus(Duration.ofHours(1));
        final var expiredToken = Jwts.builder()
            .subject(account.getEmail().value())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(issuedAt.plus(Duration.ofMinutes(15))))
            .signWith(Keys.hmacShaKeyFor(
                authProperties.secretKey().getBytes(StandardCharsets.UTF_8)))
            .compact();

        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, expiredToken)
        );

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE);
    }

    @Test
    @DisplayName("Should return 401 when tokens were revoked by a password change")
    void should_return_unauthorized_after_password_change() throws Exception {
        WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
        WireMock.setScenarioState("MANAGER_PASSWORD_CHANGED_EMAIL_SCENARIO", "SUCCESS_STATE");
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);
        final var accessToken = accessTokenFrom(login(account, plainPassword));
        final var request = new ChangePasswordRequest(
            plainPassword,
            RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"
        );

        mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                .cookie(new Cookie(ACCESS_TOKEN_NAME, accessToken))
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isNoContent());

        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, accessToken)
        );

        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE);
        waitUntilWireMockReceives(1);
    }

    @Test
    @DisplayName("Should return 403 when account was deleted after login")
    void should_return_forbidden_when_account_was_deleted_after_login() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);
        final var accessToken = accessTokenFrom(login(account, plainPassword));

        account.setIsDeleted(true);
        accountRepository.save(account);

        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, accessToken)
        );

        expectErrorStatusFrom(result, FORBIDDEN)
            .forField(CREDENTIALS_NAME, "Account is not available")
            .withTotalErrors(1);
    }

    @Test
    @DisplayName("Should return 403 with CORS headers when account was blocked after login")
    void should_return_forbidden_when_account_was_blocked_after_login() throws Exception {
        final var plainPassword = RandomStringUtils.secure().nextAlphanumeric(10);
        final var account = saveAccount(plainPassword);
        final var accessToken = accessTokenFrom(login(account, plainPassword));

        account.setIsBlocked(true);
        accountRepository.save(account);

        final var result = performCurrentAccountRequest(
            new Cookie(ACCESS_TOKEN_NAME, accessToken)
        );

        expectErrorStatusFrom(result, FORBIDDEN)
            .forField(CREDENTIALS_NAME, "Account is not available")
            .withTotalErrors(1);
        result.andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN));
    }

    private AccountEntity saveAccount(final String plainPassword) {
        return saveAccount(plainPassword, true);
    }

    private AccountEntity saveAccount(final String plainPassword, final boolean isVerified) {
        final var account = validAccountEntity()
            .password(passwordEncoder.encode(plainPassword))
            .isVerified(isVerified)
            .build();
        return accountRepository.save(account);
    }

    private MockHttpServletResponse login(final AccountEntity account, final String plainPassword)
        throws Exception {
        final var request = AuthRequest.builder()
            .email(account.getEmail().value())
            .password(plainPassword)
            .build();

        final var response = mockMvc.perform(post(AUTH_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();

        assertThat(response.getCookie(ACCESS_TOKEN_NAME)).isNotNull();
        return response;
    }

    private String accessTokenFrom(final MockHttpServletResponse response) {
        return Objects.requireNonNull(response.getCookie(ACCESS_TOKEN_NAME)).getValue();
    }

    private void waitUntilWireMockReceives(final int expectedCount) {
        await()
            .atMost(5, TimeUnit.SECONDS)
            .pollInterval(100, TimeUnit.MILLISECONDS)
            .untilAsserted(() ->
                verify(expectedCount, postRequestedFor(urlEqualTo(MANAGER_NOTIFICATION_API_URL)))
            );
    }

    private ResultActions performCurrentAccountRequest(final Cookie accessTokenCookie)
        throws Exception {
        final var builder = get(CURRENT_ACCOUNT_URL).header(ORIGIN, WEB_ORIGIN);
        if (accessTokenCookie != null) {
            builder.cookie(accessTokenCookie);
        }
        return mockMvc.perform(builder);
    }
}
