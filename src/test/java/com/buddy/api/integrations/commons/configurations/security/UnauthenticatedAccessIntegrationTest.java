package com.buddy.api.integrations.commons.configurations.security;

import static com.buddy.api.builders.account.AccountBuilder.validAccountEntity;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectErrorStatusFrom;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.HttpHeaders.ACCEPT;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.commons.configurations.properties.AuthProperties;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.integrations.IntegrationTestAbstract;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.filter.CorsFilter;

@DisplayName("Unauthenticated access to protected routes")
class UnauthenticatedAccessIntegrationTest extends IntegrationTestAbstract {

    private static final String PROTECTED_URL = "/v1/accounts/password";
    private static final String PUBLIC_URL = "/v2/pets";
    private static final String UNKNOWN_URL = "/v1/route-that-does-not-exist";
    private static final String WEB_ORIGIN = "http://localhost:3000";
    private static final String DISALLOWED_ORIGIN = "http://evil.example";
    private static final String INVALID_TOKEN = "invalid.malformed.token";
    private static final String ACCESS_TOKEN_FIELD = "access-token";
    private static final String UNAUTHORIZED_MESSAGE =
        "Access token is missing, invalid or expired";
    private static final String BEARER_CHALLENGE = "Bearer";
    private static final String BASIC = "Basic ";

    @Autowired
    private AuthProperties authProperties;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private SecurityFilterChain securityFilterChain;

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers when token is missing")
    void should_return_unauthorized_with_cors_when_token_is_missing() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when access token cookie is invalid")
    void should_return_unauthorized_with_cors_when_cookie_is_invalid() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .cookie(new Cookie(ACCESS_TOKEN_NAME, INVALID_TOKEN)));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when Authorization bearer token is invalid")
    void should_return_unauthorized_with_cors_when_bearer_token_is_invalid() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .header(AUTHORIZATION, BEARER + INVALID_TOKEN));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return the 401 JSON error body when the client accepts only HTML")
    void should_return_json_unauthorized_when_client_accepts_html() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .header(ACCEPT, MediaType.TEXT_HTML_VALUE));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when Authorization uses the Basic scheme")
    void should_return_unauthorized_with_cors_when_authorization_is_basic() throws Exception {
        final var credentials = RandomStringUtils.secure().nextAlphanumeric(10) + ":"
            + RandomStringUtils.secure().nextAlphanumeric(10);
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .header(AUTHORIZATION, BASIC + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8))));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when Authorization bearer token is empty")
    void should_return_unauthorized_with_cors_when_bearer_token_is_empty() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .header(AUTHORIZATION, BEARER));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when access token cookie is empty")
    void should_return_unauthorized_with_cors_when_cookie_is_empty() throws Exception {
        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .cookie(new Cookie(ACCESS_TOKEN_NAME, "")));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when access token is expired")
    void should_return_unauthorized_with_cors_when_token_is_expired() throws Exception {
        final var account = saveAccount();
        final var issuedAt = Instant.now().minus(Duration.ofHours(1));
        final var expiredToken = Jwts.builder()
            .subject(account.getEmail().value())
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(issuedAt.plus(Duration.ofMinutes(15))))
            .signWith(Keys.hmacShaKeyFor(
                authProperties.secretKey().getBytes(StandardCharsets.UTF_8)))
            .compact();

        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .cookie(new Cookie(ACCESS_TOKEN_NAME, expiredToken)));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should serve a public route as anonymous when the token account was deleted")
    void should_serve_public_route_when_token_account_was_deleted() throws Exception {
        final var accessToken = accessTokenOfDeletedAccount();

        mockMvc.perform(get(PUBLIC_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .cookie(new Cookie(ACCESS_TOKEN_NAME, accessToken)))
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Should return 401 with Bearer challenge and CORS headers "
        + "when the token account was deleted")
    void should_return_unauthorized_with_cors_when_token_account_was_deleted() throws Exception {
        final var accessToken = accessTokenOfDeletedAccount();

        final var result = mockMvc.perform(patch(PROTECTED_URL)
            .header(ORIGIN, WEB_ORIGIN)
            .cookie(new Cookie(ACCESS_TOKEN_NAME, accessToken)));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should answer the CORS preflight of a protected route without a token")
    void should_answer_preflight_of_protected_route() throws Exception {
        mockMvc.perform(options(PROTECTED_URL)
                .header(ORIGIN, WEB_ORIGIN)
                .header(ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.PATCH.name())
                .header(ACCESS_CONTROL_REQUEST_HEADERS, "content-type"))
            .andExpect(status().isOk())
            .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, WEB_ORIGIN))
            .andExpect(header().string(
                ACCESS_CONTROL_ALLOW_METHODS,
                containsString(HttpMethod.PATCH.name())))
            .andExpect(header().string(ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    @DisplayName("Should reject a protected route called without a token from a disallowed origin")
    void should_reject_disallowed_origin_without_cors_headers() throws Exception {
        mockMvc.perform(patch(PROTECTED_URL)
                .header(ORIGIN, DISALLOWED_ORIGIN))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN))
            .andExpect(content().string("Invalid CORS request"));
    }

    @Test
    @DisplayName("Should return 401 for a route that does not exist when token is missing")
    void should_return_unauthorized_for_unknown_route_without_token() throws Exception {
        final var result = mockMvc.perform(get(UNKNOWN_URL)
            .header(ORIGIN, WEB_ORIGIN));

        expectUnauthorizedWithCors(result);
    }

    @Test
    @DisplayName("Should register the CORS filter only inside the security filter chain")
    void should_register_cors_filter_only_in_security_filter_chain() {
        assertThat(applicationContext.getBeansOfType(CorsFilter.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(FilterRegistrationBean.class).values())
            .extracting(FilterRegistrationBean::getFilter)
            .noneMatch(CorsFilter.class::isInstance);
        assertThat(securityFilterChain.getFilters())
            .filteredOn(CorsFilter.class::isInstance)
            .hasSize(1);
    }

    private AccountEntity saveAccount() {
        return accountRepository.save(validAccountEntity()
            .password(passwordEncoder.encode(RandomStringUtils.secure().nextAlphanumeric(12)))
            .build());
    }

    private String accessTokenOfDeletedAccount() {
        final var account = saveAccount();
        final var accessToken = jwtUtil.generateAccessToken(
            account.getEmail().value(),
            List.of("ROLE_USER")
        );
        accountRepository.delete(account);
        assertThat(accountRepository.findById(account.getAccountId())).isEmpty();
        return accessToken;
    }

    private void expectUnauthorizedWithCors(final ResultActions result) throws Exception {
        expectErrorStatusFrom(result, UNAUTHORIZED)
            .forField(ACCESS_TOKEN_FIELD, UNAUTHORIZED_MESSAGE)
            .withTotalErrors(1);
        result
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(header().string(WWW_AUTHENTICATE, BEARER_CHALLENGE))
            .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, WEB_ORIGIN))
            .andExpect(header().string(ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }
}
