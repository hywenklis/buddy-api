package com.buddy.api.commons.configurations.security.jwt;

import com.buddy.api.commons.configurations.cache.CacheKeys;
import io.github.resilience4j.retry.annotation.Retry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenBlocklistService {

    private static final String RESILIENCE_INSTANCE = "tokenBlocklist";
    private static final String KEY_PREFIX = CacheKeys.APP_PREFIX + "jwt:blocklist:";
    private static final String REVOKE_ALL_PREFIX = CacheKeys.APP_PREFIX + "jwt:revoke_all:";
    // TODO: remover a leitura das chaves legadas 30 dias após o deploy (issue de limpeza).
    private static final String LEGACY_KEY_PREFIX = "jwt:blocklist:";
    private static final String LEGACY_REVOKE_ALL_PREFIX = "jwt:revoke_all:";
    private static final int HEX_SINGLE_DIGIT_LENGTH = 1;

    private final StringRedisTemplate redisTemplate;

    @Retry(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackBlockToken")
    public void blockToken(final String token, final long expirationInSeconds) {
        if (expirationInSeconds <= 0) {
            return;
        }
        final String key = KEY_PREFIX + tokenHash(token);
        redisTemplate.opsForValue().set(key, "blocked", Duration.ofSeconds(expirationInSeconds));
        log.debug("Token blocked for {} seconds", expirationInSeconds);
    }

    public void fallbackBlockToken(final String token,
                                   final long expirationInSeconds,
                                   final Throwable ex) {
        log.error("Failed to block token in Redis after retry attempts: {}",
            ex.getMessage(), ex);
    }

    @Retry(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackIsBlocked")
    public boolean isBlocked(final String token) {
        final String hash = tokenHash(token);
        final Long found = redisTemplate.countExistingKeys(
            List.of(KEY_PREFIX + hash, LEGACY_KEY_PREFIX + hash));
        return found != null && found > 0;
    }

    public boolean fallbackIsBlocked(final String token, final Throwable ex) {
        log.error("Failed to check if token is blocked in Redis after retries: {}",
            ex.getMessage(), ex);
        return false;
    }

    @Retry(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackRevokeAllUserTokens")
    public void revokeAllUserTokens(final String email) {
        final String key = REVOKE_ALL_PREFIX + email;
        long revokeTimestamp = Instant.now().toEpochMilli();
        redisTemplate.opsForValue().set(
            key,
            String.valueOf(revokeTimestamp),
            Duration.ofDays(30)
        );
        log.debug("All tokens revoked for user {} at {}", email, revokeTimestamp);
    }

    public void fallbackRevokeAllUserTokens(final String email, final Throwable ex) {
        log.error("Failed to revoke tokens in Redis for user {} after retries: {}",
            email, ex.getMessage(), ex);
    }

    @Retry(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackIsUserTokensRevoked")
    public boolean isUserTokensRevoked(final String email, final long issuedAtEpochMilli) {
        final List<String> revokedAt = redisTemplate.opsForValue().multiGet(
            List.of(REVOKE_ALL_PREFIX + email, LEGACY_REVOKE_ALL_PREFIX + email));
        return revokedAt != null && revokedAt.stream()
            .filter(Objects::nonNull)
            .mapToLong(Long::parseLong)
            .anyMatch(timestamp -> issuedAtEpochMilli < timestamp);
    }

    public boolean fallbackIsUserTokensRevoked(final String email,
                                               final long issuedAtEpochMilli,
                                               final Throwable ex) {
        log.error("Failed to check revoked tokens in Redis for user {} after retries: {}",
            email, ex.getMessage(), ex);
        return false;
    }

    @SneakyThrows
    private String tokenHash(final String token) {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hashBytes = digest.digest(token.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexString = new StringBuilder(2 * hashBytes.length);
        for (byte b : hashBytes) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == HEX_SINGLE_DIGIT_LENGTH) {
                hexString.append('0');
            }
            hexString.append(hex);
        }
        return hexString.toString();
    }
}
