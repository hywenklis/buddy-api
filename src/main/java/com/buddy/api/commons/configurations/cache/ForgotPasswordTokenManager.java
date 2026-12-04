package com.buddy.api.commons.configurations.cache;

import io.github.resilience4j.retry.annotation.Retry;
import jakarta.annotation.PostConstruct;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ForgotPasswordTokenManager {
    private static final String RESILIENCE_INSTANCE = "tokenBlocklist";
    private static final String GET_AND_DELETE_SCRIPT =
        "local value = redis.call('get', KEYS[1]); "
            + "if value then redis.call('del', KEYS[1]); end; return value";
    private static final String DELETE_IF_CURRENT_SCRIPT =
        "if redis.call('get', KEYS[1]) == ARGV[1] then "
            + "return redis.call('del', KEYS[1]) else return 0 end";
    private static final String CURRENT_TOKEN_KEY_PREFIX = "email:";

    private final CacheInitializer cacheInitializer;
    private final RedisConnectionFactory redisConnectionFactory;
    private Cache forgotPasswordTokenCache;

    @PostConstruct
    public void init() {
        this.forgotPasswordTokenCache = cacheInitializer.initializeForgotPasswordTokenCache();
    }

    public String generateAndStoreToken(final String userEmail) {
        String token = UUID.randomUUID().toString();
        forgotPasswordTokenCache.put(token, userEmail);
        forgotPasswordTokenCache.put(currentTokenKey(userEmail), token);
        return token;
    }

    public String getEmailByToken(final String token) {
        if (token == null || token.startsWith(CURRENT_TOKEN_KEY_PREFIX)) {
            return null;
        }
        Cache.ValueWrapper valueWrapper = forgotPasswordTokenCache.get(token);
        if (valueWrapper != null && valueWrapper.get() != null) {
            return (String) valueWrapper.get();
        }
        return null;
    }

    public String consumeToken(final String token) {
        if (token == null || token.startsWith(CURRENT_TOKEN_KEY_PREFIX)) {
            return null;
        }
        RedisCache redisCache = (RedisCache) forgotPasswordTokenCache;
        var cacheConfiguration = redisCache.getCacheConfiguration();
        byte[] key = serializeKey(cacheConfiguration, redisCache.getName(), token);
        byte[] value;

        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            try {
                value = connection.stringCommands().getDel(key);
            } catch (UnsupportedOperationException | RedisSystemException exception) {
                value = connection.scriptingCommands().eval(
                    GET_AND_DELETE_SCRIPT.getBytes(StandardCharsets.UTF_8),
                    ReturnType.VALUE,
                    1,
                    key
                );
            }
        }

        String email = deserializeValue(cacheConfiguration, value);
        return email != null && releaseCurrentToken(redisCache, email, token) ? email : null;
    }

    public void invalidateToken(final String token) {
        forgotPasswordTokenCache.evict(token);
    }

    @Retry(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackInvalidateAllTokens")
    public void invalidateAllTokens(final String userEmail) {
        forgotPasswordTokenCache.evict(currentTokenKey(userEmail));
    }

    public void fallbackInvalidateAllTokens(final String userEmail, final Throwable ex) {
        log.error("Failed to invalidate forgot-password tokens in Redis after retries: {}",
            ex.getMessage(), ex);
    }

    private boolean releaseCurrentToken(
        final RedisCache redisCache,
        final String email,
        final String token
    ) {
        var cacheConfiguration = redisCache.getCacheConfiguration();
        byte[] key = serializeKey(cacheConfiguration, redisCache.getName(), currentTokenKey(email));
        byte[] expectedToken = toBytes(cacheConfiguration.getValueSerializationPair().write(token));

        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            Long deleted = connection.scriptingCommands().eval(
                DELETE_IF_CURRENT_SCRIPT.getBytes(StandardCharsets.UTF_8),
                ReturnType.INTEGER,
                1,
                key,
                expectedToken
            );
            return Long.valueOf(1L).equals(deleted);
        }
    }

    private String currentTokenKey(final String email) {
        return CURRENT_TOKEN_KEY_PREFIX + email;
    }

    private byte[] serializeKey(
        final org.springframework.data.redis.cache.RedisCacheConfiguration cacheConfiguration,
        final String cacheName,
        final String token
    ) {
        String cacheKey = cacheConfiguration.getKeyPrefixFor(cacheName) + token;
        return toBytes(cacheConfiguration.getKeySerializationPair().write(cacheKey));
    }

    private String deserializeValue(
        final org.springframework.data.redis.cache.RedisCacheConfiguration cacheConfiguration,
        final byte[] value
    ) {
        if (value == null) {
            return null;
        }
        Object deserialized = cacheConfiguration.getValueSerializationPair()
            .read(ByteBuffer.wrap(value));
        return deserialized instanceof String email ? email : null;
    }

    private byte[] toBytes(final ByteBuffer buffer) {
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }
}
