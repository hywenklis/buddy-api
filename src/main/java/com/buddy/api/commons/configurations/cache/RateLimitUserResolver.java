package com.buddy.api.commons.configurations.cache;

import com.buddy.api.commons.configurations.cache.annotations.RateLimited;
import com.buddy.api.commons.configurations.security.jwt.JwtUtil;
import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import io.jsonwebtoken.JwtException;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
@RequiredArgsConstructor
public class RateLimitUserResolver {

    private final JwtUtil jwtUtil;
    private final TokenBlocklistService tokenBlocklistService;

    public Optional<String> resolve(final RateLimited.UserKey userKey) {
        return switch (userKey) {
            case AUTHENTICATED_USER -> authenticatedUsername();
            case REFRESH_TOKEN -> refreshTokenSubject();
            case NONE -> Optional.empty();
        };
    }

    private Optional<String> authenticatedUsername() {
        return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
            .filter(authentication -> !(authentication instanceof AnonymousAuthenticationToken))
            .filter(Authentication::isAuthenticated)
            .map(Authentication::getName)
            .map(this::normalize)
            .filter(StringUtils::isNotBlank);
    }

    private Optional<String> refreshTokenSubject() {
        return Optional.ofNullable(RequestContextHolder.getRequestAttributes())
            .map(ServletRequestAttributes.class::cast)
            .map(ServletRequestAttributes::getRequest)
            .flatMap(jwtUtil::extractRefreshToken)
            .flatMap(this::verifiedSubject);
    }

    private Optional<String> verifiedSubject(final String token) {
        try {
            return Optional.ofNullable(jwtUtil.getEmailFromToken(token))
                .map(this::normalize)
                .filter(StringUtils::isNotBlank)
                .filter(subject -> !tokenBlocklistService.isBlocked(token))
                .filter(subject -> !tokenBlocklistService.isUserTokensRevoked(subject,
                    jwtUtil.getIssuedAtMillisFromToken(token)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private String normalize(final String user) {
        return user.trim().toLowerCase(Locale.ROOT);
    }
}
