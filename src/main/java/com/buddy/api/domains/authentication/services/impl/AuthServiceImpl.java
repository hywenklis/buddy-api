package com.buddy.api.domains.authentication.services.impl;

import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.ADMIN;

import com.buddy.api.commons.configurations.security.jwt.JwtUtil;
import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import com.buddy.api.commons.exceptions.AccountBlockedException;
import com.buddy.api.commons.exceptions.AccountNotVerifiedException;
import com.buddy.api.commons.exceptions.AuthenticationException;
import com.buddy.api.domains.account.services.UpdateAccount;
import com.buddy.api.domains.authentication.dtos.AuthDto;
import com.buddy.api.domains.authentication.services.AuthService;
import com.buddy.api.domains.profile.dtos.ProfileDto;
import com.buddy.api.domains.profile.services.FindProfile;
import com.buddy.api.domains.valueobjects.EmailAddress;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);
    private static final String REFRESH_TOKEN_FIELD = "refresh-token";
    private static final String INVALID_REFRESH_TOKEN_MSG =
        "Invalid refresh token or token expired";

    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final FindProfile findProfile;
    private final JwtUtil jwtUtil;
    private final UpdateAccount updateAccount;
    private final TokenBlocklistService blocklistService;

    @Override
    @Transactional
    public AuthDto authenticate(final AuthDto authDto) {
        UserDetails userDetails = authenticateUser(authDto.email(), authDto.password());
        final String normalizedEmail = userDetails.getUsername();
        List<String> profileAuthorities = extractAuthorities(userDetails);
        List<ProfileDto> filteredProfiles = fetchAndFilterProfiles(normalizedEmail);

        String accessToken = jwtUtil.generateAccessToken(normalizedEmail, profileAuthorities);
        String refreshToken = jwtUtil.generateRefreshToken(
            normalizedEmail,
            UUID.randomUUID().toString()
        );

        updateAccount.updateLastLogin(normalizedEmail, LocalDateTime.now());
        log.info("Authentication successful for user: {}", normalizedEmail);

        return new AuthDto(
            normalizedEmail,
            null,
            filteredProfiles,
            accessToken,
            refreshToken
        );
    }

    @Override
    @Transactional(readOnly = true)
    public AuthDto refreshToken(final HttpServletRequest request) {
        try {
            String refreshToken = extractRefreshToken(request)
                .orElseThrow(() -> {
                    log.warn("No valid refresh token found in request");
                    return new AuthenticationException("Refresh token is required",
                        REFRESH_TOKEN_FIELD);
                });

            if (blocklistService.isBlocked(refreshToken)) {
                log.warn("Attempt to use blocked refresh token");
                throw new AuthenticationException(INVALID_REFRESH_TOKEN_MSG,
                    REFRESH_TOKEN_FIELD);
            }

            final String tokenSubject = jwtUtil.getEmailFromToken(refreshToken);
            if (tokenSubject == null || tokenSubject.isBlank()) {
                log.warn("Refresh token subject is null or blank");
                throw new AuthenticationException(
                    INVALID_REFRESH_TOKEN_MSG,
                    REFRESH_TOKEN_FIELD
                );
            }

            final String normalizedEmail = new EmailAddress(tokenSubject).value();
            UserDetails userDetails = userDetailsService.loadUserByUsername(normalizedEmail);

            long issuedAtMs = jwtUtil.getIssuedAtMillisFromToken(refreshToken);
            if (blocklistService.isUserTokensRevoked(normalizedEmail, issuedAtMs)) {
                log.warn("Global token revocation triggered for email: {}", normalizedEmail);
                throw new AuthenticationException(
                    INVALID_REFRESH_TOKEN_MSG,
                    REFRESH_TOKEN_FIELD
                );
            }

            if (!jwtUtil.validateToken(refreshToken, tokenSubject)) {
                log.warn("Invalid refresh token for email: {}", normalizedEmail);
                throw new AuthenticationException("Invalid refresh token", REFRESH_TOKEN_FIELD);
            }

            final String canonicalEmail = userDetails.getUsername();
            if (!normalizedEmail.equals(canonicalEmail)) {
                log.warn("Token subject mismatch for email: {}", normalizedEmail);
                throw new AuthenticationException(
                    INVALID_REFRESH_TOKEN_MSG,
                    REFRESH_TOKEN_FIELD
                );
            }
            List<String> authorities = extractAuthorities(userDetails);
            String newAccessToken = jwtUtil.generateAccessToken(canonicalEmail, authorities);
            String newRefreshToken = jwtUtil.generateRefreshToken(
                canonicalEmail,
                UUID.randomUUID().toString()
            );

            blockToken(refreshToken);

            log.info("Refresh token successful for email: {}", canonicalEmail);
            return new AuthDto(canonicalEmail, null, null, newAccessToken, newRefreshToken);
        } catch (JwtException e) {
            log.error("Error refreshing token: {}", e.getMessage());
            throw new AuthenticationException(
                INVALID_REFRESH_TOKEN_MSG,
                REFRESH_TOKEN_FIELD
            );
        }
    }

    private UserDetails authenticateUser(final String email, final String password) {
        try {
            final var authResult = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, password)
            );

            return (UserDetails) authResult.getPrincipal();

        } catch (DisabledException ex) {
            log.warn("Attempt to login to deleted account: {}", email);
            throw new AccountNotVerifiedException("email", "account no longer active");
        } catch (LockedException ex) {
            throw new AccountBlockedException("email", "account blocked contact support");
        } catch (org.springframework.security.core.AuthenticationException ex) {
            log.error("Authentication failed for user: {}", email, ex);
            throw new AuthenticationException("incorrect email or password", "credentials");
        }
    }

    private List<String> extractAuthorities(final UserDetails userDetails) {
        return userDetails.getAuthorities().stream()
            .map(Object::toString)
            .toList();
    }

    private List<ProfileDto> fetchAndFilterProfiles(final String email) {
        List<ProfileDto> profiles = findProfile.findByAccountEmail(new EmailAddress(email));
        return profiles.stream()
            .filter(profile -> !profile.isDeleted())
            .filter(profile -> !profile.profileType().equals(ADMIN))
            .toList();
    }

    private Optional<String> extractRefreshToken(final HttpServletRequest request) {
        return jwtUtil.extractRefreshToken(request);
    }

    @Override
    public void logout(final String token) {
        try {
            Optional.ofNullable(jwtUtil.getExpirationInstantFromToken(token))
                .map(expiration -> Duration.between(Instant.now(), expiration).getSeconds())
                .filter(secondsLeft -> secondsLeft > 0)
                .ifPresent(secondsLeft -> blocklistService.blockToken(token, secondsLeft));
        } catch (JwtException e) {
            log.warn("Invalid token on logout: {}", e.getMessage());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void logoutComplete(final HttpServletRequest request) {
        final var accessToken = jwtUtil.extractAccessToken(request)
            .orElseThrow(() -> {
                log.warn("Logout attempted without access token - partial logout detected");
                return new AuthenticationException(
                    "Access token is required",
                    "access-token"
                );
            });

        final var refreshToken = jwtUtil.extractRefreshToken(request)
            .orElseThrow(() -> {
                log.warn("Logout attempted without refresh token - this is a security risk");
                return new AuthenticationException(
                    "Refresh token is required",
                    "refresh-token"
                );
            });

        try {
            final var userEmail = jwtUtil.getEmailFromTokenAllowingExpired(accessToken);
            jwtUtil.getEmailFromTokenAllowingExpired(refreshToken);
            log.info("User {} initiated logout - blocking all tokens", userEmail);

            blockToken(accessToken);
            blockToken(refreshToken);

            log.info(
                "User {} successfully logged out - both access and refresh tokens blocked",
                userEmail);
        } catch (JwtException e) {
            log.warn("Error during logout - invalid token format: {}", e.getMessage());
            throw new AuthenticationException(
                "Invalid token format",
                "token"
            );
        }
    }

    private void blockToken(final String token) {
        jwtUtil.getExpirationInstantAllowingExpired(token)
            .map(expiration -> Duration.between(Instant.now(), expiration).getSeconds())
            .filter(secondsLeft -> secondsLeft > 0)
            .ifPresentOrElse(
                secondsLeft -> {
                    blocklistService.blockToken(token, secondsLeft);
                    log.debug("Token blocked successfully for {} seconds", secondsLeft);
                },
                () -> log.debug("Token already expired, no need to block")
            );
    }
}
