package com.buddy.api.units.commons.configurations.secutiry.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import com.buddy.api.units.UnitTestAbstract;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class TokenBlocklistServiceTest extends UnitTestAbstract {
    private static final String TEST_JWT = "test.jwt";
    private static final String JWT_BLOCKLIST_PREFIX = "buddy-api:jwt:blocklist:";
    private static final String TEST_EMAIL = "test@example.com";
    private static final String JWT_REVOKE_ALL_PREFIX = "buddy-api:jwt:revoke_all:test@example.com";
    private static final int HEX_LENGTH_SINGLE_DIGIT = 1;


    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private TokenBlocklistService tokenBlocklistService;

    @Test
    @DisplayName("Should block token when expiration is positive")
    void blockToken_positiveExpiration() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        tokenBlocklistService.blockToken(TEST_JWT, 3600);

        verify(redisTemplate).opsForValue();
        verify(valueOperations).set(JWT_BLOCKLIST_PREFIX + hashToken(TEST_JWT), "blocked",
            Duration.ofSeconds(3600));
    }

    @Test
    @DisplayName("Should not block token when expiration is zero or negative")
    void blockToken_negativeOrZeroExpiration() {
        tokenBlocklistService.blockToken(TEST_JWT, 0);
        tokenBlocklistService.blockToken(TEST_JWT, -10);

        verify(redisTemplate, never()).opsForValue();
    }

    @Test
    @DisplayName("Should return true when token is in blocklist")
    void isBlocked_true() {
        when(redisTemplate.countExistingKeys(blocklistKeys())).thenReturn(1L);

        boolean result = tokenBlocklistService.isBlocked(TEST_JWT);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should return false when token is not in blocklist")
    void isBlocked_false() {
        when(redisTemplate.countExistingKeys(blocklistKeys())).thenReturn(0L);

        boolean result = tokenBlocklistService.isBlocked(TEST_JWT);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should return false when the key count is null")
    void isBlocked_null() {
        when(redisTemplate.countExistingKeys(blocklistKeys())).thenReturn(null);

        boolean result = tokenBlocklistService.isBlocked(TEST_JWT);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should block all tokens for a user")
    void revokeAllUserTokens() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        
        tokenBlocklistService.revokeAllUserTokens(TEST_EMAIL);

        verify(redisTemplate).opsForValue();
        verify(valueOperations).set(
            org.mockito.ArgumentMatchers.eq(JWT_REVOKE_ALL_PREFIX),
            org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.eq(Duration.ofDays(30))
        );
    }

    @Test
    @DisplayName("Should return true when token was issued before revocation timestamp")
    void isUserTokensRevoked_true() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(Arrays.asList("1000", null));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 500);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should return false when token was issued after revocation timestamp")
    void isUserTokensRevoked_false() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(Arrays.asList("1000", null));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 2000);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should return false when no revocation timestamp exists")
    void isUserTokensRevoked_null() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(Arrays.asList(null, null));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 500);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should return true when token issued at same second but before revocation")
    void isUserTokensRevoked_sameLogicalInstant() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(Arrays.asList("1000500", null));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 1000000L);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should return true when only the legacy blocklist key exists")
    void isBlocked_onlyLegacyKey() {
        givenExistingKeys("jwt:blocklist:" + hashToken(TEST_JWT));

        boolean result = tokenBlocklistService.isBlocked(TEST_JWT);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should return true when only the legacy revocation key exists")
    void isUserTokensRevoked_onlyLegacyKey() {
        givenStoredValues(Map.of("jwt:revoke_all:" + TEST_EMAIL, "3000"));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 2000);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should honor the current revocation key when it is newer than the legacy one")
    void isUserTokensRevoked_newerCurrentRevocation() {
        givenStoredValues(Map.of(
            JWT_REVOKE_ALL_PREFIX, "3000",
            "jwt:revoke_all:" + TEST_EMAIL, "1000"));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 2000);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should honor a newer revocation stored under the legacy key")
    void isUserTokensRevoked_newerLegacyRevocation() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(List.of("1000", "3000"));

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 2000);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("Should return false when the revocation lookup returns null")
    void isUserTokensRevoked_nullList() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(revokeKeys())).thenReturn(null);

        boolean result = tokenBlocklistService.isUserTokensRevoked(TEST_EMAIL, 500);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should execute fallbackBlockToken without throwing exception")
    void fallbackBlockToken_shouldHandleGracefully() {
        tokenBlocklistService.fallbackBlockToken(
            TEST_JWT, 3600, new RuntimeException("Redis connection error"));
    }

    @Test
    @DisplayName("Should execute fallbackRevokeAllUserTokens without throwing exception")
    void fallbackRevokeAllUserTokens_shouldHandleGracefully() {
        tokenBlocklistService.fallbackRevokeAllUserTokens(
            TEST_EMAIL, new RuntimeException("Redis connection error"));
    }

    @Test
    @DisplayName("Should execute fallbackIsBlocked and return false")
    void fallbackIsBlocked_shouldReturnFalse() {
        boolean result = tokenBlocklistService.fallbackIsBlocked(
            TEST_JWT, new RuntimeException("Redis connection error"));

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should execute fallbackIsUserTokensRevoked and return false")
    void fallbackIsUserTokensRevoked_shouldReturnFalse() {
        boolean result = tokenBlocklistService.fallbackIsUserTokensRevoked(
            TEST_EMAIL, 1000L, new RuntimeException("Redis connection error"));

        assertThat(result).isFalse();
    }

    private List<String> blocklistKeys() {
        final String hash = hashToken(TEST_JWT);
        return List.of(JWT_BLOCKLIST_PREFIX + hash, "jwt:blocklist:" + hash);
    }

    private List<String> revokeKeys() {
        return List.of(JWT_REVOKE_ALL_PREFIX, "jwt:revoke_all:" + TEST_EMAIL);
    }

    private void givenExistingKeys(final String... existingKeys) {
        final Set<String> stored = Set.of(existingKeys);
        when(redisTemplate.countExistingKeys(anyCollection())).thenAnswer(invocation ->
            invocation.<Collection<String>>getArgument(0).stream()
                .filter(stored::contains)
                .count());
    }

    private void givenStoredValues(final Map<String, String> stored) {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.multiGet(anyCollection())).thenAnswer(invocation ->
            invocation.<Collection<String>>getArgument(0).stream()
                .map(stored::get)
                .toList());
    }

    private String hashToken(final String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder(2 * hashBytes.length);
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == HEX_LENGTH_SINGLE_DIGIT) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
