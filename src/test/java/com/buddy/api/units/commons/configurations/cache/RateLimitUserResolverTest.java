package com.buddy.api.units.commons.configurations.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.cache.RateLimitUserResolver;
import com.buddy.api.commons.configurations.cache.annotations.RateLimited;
import com.buddy.api.commons.configurations.security.jwt.JwtUtil;
import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import com.buddy.api.units.UnitTestAbstract;
import com.buddy.api.utils.RandomEmailUtils;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class RateLimitUserResolverTest extends UnitTestAbstract {

    private static final long ISSUED_AT_MS = 1_700_000_000_000L;

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private TokenBlocklistService tokenBlocklistService;

    @InjectMocks
    private RateLimitUserResolver resolver;

    @AfterEach
    void clearContexts() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Should resolve no user for routes without a user key")
    void should_resolve_no_user_when_user_key_is_none() {
        bindRequest();
        authenticate(lowerCaseEmail());

        assertThat(resolver.resolve(RateLimited.UserKey.NONE)).isEmpty();
        verifyNoInteractions(jwtUtil, tokenBlocklistService);
    }

    @Test
    @DisplayName("Should resolve the authenticated user in lower case")
    void should_resolve_authenticated_user() {
        final String email = lowerCaseEmail();
        authenticate(" " + email.toUpperCase(Locale.ROOT) + " ");

        assertThat(resolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER)).contains(email);
    }

    @Test
    @DisplayName("Should not resolve an anonymous authentication")
    void should_not_resolve_anonymous_authentication() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
            "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        assertThat(resolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER)).isEmpty();
    }

    @Test
    @DisplayName("Should not resolve an unauthenticated token")
    void should_not_resolve_unauthenticated_token() {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.unauthenticated(lowerCaseEmail(), null));

        assertThat(resolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER)).isEmpty();
    }

    @Test
    @DisplayName("Should ignore the refresh token when resolving the authenticated user")
    void should_ignore_refresh_token_for_authenticated_user() {
        bindRequest();

        assertThat(resolver.resolve(RateLimited.UserKey.AUTHENTICATED_USER)).isEmpty();
        verifyNoInteractions(jwtUtil, tokenBlocklistService);
    }

    @Test
    @DisplayName("Should resolve the verified refresh token subject")
    void should_resolve_verified_refresh_token_subject() {
        final String email = lowerCaseEmail();
        stubRefreshToken(bindRequest(), email);

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).contains(email);
    }

    @Test
    @DisplayName("Should resolve the refresh token owner instead of the authenticated user")
    void should_resolve_refresh_token_owner_over_authenticated_user() {
        final String refreshOwner = lowerCaseEmail();
        authenticate(lowerCaseEmail());
        stubRefreshToken(bindRequest(), refreshOwner);

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).contains(refreshOwner);
    }

    @Test
    @DisplayName("Should resolve and check revocation with the lower case refresh token subject")
    void should_normalize_refresh_token_subject() {
        final String email = lowerCaseEmail();
        stubRefreshToken(bindRequest(), " " + email.toUpperCase(Locale.ROOT) + " ");

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).contains(email);
        verify(tokenBlocklistService).isUserTokensRevoked(email, ISSUED_AT_MS);
    }

    @Test
    @DisplayName("Should not resolve a refresh token with an invalid signature or check the "
        + "blocklist")
    void should_not_resolve_refresh_token_with_invalid_signature() {
        final MockHttpServletRequest request = bindRequest();
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.of(REFRESH_TOKEN));
        when(jwtUtil.getEmailFromToken(REFRESH_TOKEN))
            .thenThrow(new JwtException("invalid signature"));

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
        verifyNoInteractions(tokenBlocklistService);
    }

    @Test
    @DisplayName("Should not resolve an expired refresh token")
    void should_not_resolve_expired_refresh_token() {
        final MockHttpServletRequest request = bindRequest();
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.of(REFRESH_TOKEN));
        when(jwtUtil.getEmailFromToken(REFRESH_TOKEN))
            .thenThrow(new ExpiredJwtException(null, null, "expired"));

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
    }

    @Test
    @DisplayName("Should not resolve a blocked refresh token")
    void should_not_resolve_blocked_refresh_token() {
        final MockHttpServletRequest request = bindRequest();
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.of(REFRESH_TOKEN));
        when(jwtUtil.getEmailFromToken(REFRESH_TOKEN)).thenReturn(lowerCaseEmail());
        when(tokenBlocklistService.isBlocked(REFRESH_TOKEN)).thenReturn(true);

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
        verifyNoMoreInteractions(jwtUtil, tokenBlocklistService);
    }

    @Test
    @DisplayName("Should not resolve a refresh token issued before the user tokens were revoked")
    void should_not_resolve_revoked_refresh_token() {
        final String email = lowerCaseEmail();
        stubRefreshToken(bindRequest(), email);
        when(tokenBlocklistService.isUserTokensRevoked(email, ISSUED_AT_MS)).thenReturn(true);

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
    }

    @Test
    @DisplayName("Should not resolve a refresh token with a blank subject")
    void should_not_resolve_refresh_token_with_blank_subject() {
        final MockHttpServletRequest request = bindRequest();
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.of(REFRESH_TOKEN));
        when(jwtUtil.getEmailFromToken(REFRESH_TOKEN)).thenReturn(" ");

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
        verifyNoInteractions(tokenBlocklistService);
    }

    @Test
    @DisplayName("Should not resolve a user when the request has no refresh token")
    void should_not_resolve_without_refresh_token() {
        final MockHttpServletRequest request = bindRequest();
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.empty());

        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
        verifyNoInteractions(tokenBlocklistService);
    }

    @Test
    @DisplayName("Should not resolve a refresh token user outside a request")
    void should_not_resolve_refresh_token_user_outside_request() {
        assertThat(resolver.resolve(RateLimited.UserKey.REFRESH_TOKEN)).isEmpty();
        verifyNoInteractions(jwtUtil, tokenBlocklistService);
    }

    private void stubRefreshToken(final MockHttpServletRequest request, final String subject) {
        when(jwtUtil.extractRefreshToken(request)).thenReturn(Optional.of(REFRESH_TOKEN));
        when(jwtUtil.getEmailFromToken(REFRESH_TOKEN)).thenReturn(subject);
        when(jwtUtil.getIssuedAtMillisFromToken(REFRESH_TOKEN)).thenReturn(ISSUED_AT_MS);
    }

    private void authenticate(final String email) {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(email, null, List.of()));
    }

    private MockHttpServletRequest bindRequest() {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private String lowerCaseEmail() {
        return RandomEmailUtils.generateValidEmail().toLowerCase(Locale.ROOT);
    }
}
