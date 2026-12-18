package com.buddy.api.integrations.clients.manager;

import com.buddy.api.commons.configurations.cache.CacheKeys;
import com.buddy.api.commons.configurations.properties.ManagerApiProperties;
import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.request.ManagerEmailContent;
import com.buddy.api.integrations.clients.manager.request.ManagerGatewayRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManagerService {
    private static final String MANAGER_API_TOKEN_CACHE_KEY =
        CacheKeys.APP_PREFIX + "manager-token";
    private static final String INTEGRATION_NAME = "manager-api";
    private static final String RESILIENCE_INSTANCE = "managerApi";

    private final ManagerClient managerClient;
    private final ManagerApiProperties managerApiProperties;
    private final ApiClientExecutor apiClientExecutor;
    private final ExternalIntegrationFallback integrationFallback;
    private final RedisTemplate<String, String> redisTemplate;
    private final Object tokenLock = new Object();

    public String getValidToken() {
        final Optional<String> cachedToken = findTokenInCache();
        if (cachedToken.isPresent()) {
            log.debug("Using cached Manager API token from Redis.");
            return cachedToken.get();
        }

        synchronized (tokenLock) {
            return findTokenInCache().orElseGet(this::authenticateAndCacheToken);
        }
    }

    @Retry(name = RESILIENCE_INSTANCE)
    @CircuitBreaker(name = RESILIENCE_INSTANCE, fallbackMethod = "fallbackSendEmailNotification")
    public void sendEmailNotification(final List<String> recipients,
                                      final String from,
                                      final String subject,
                                      final String body
    ) {
        log.info("Preparing to send email notification to Manager API gateway");
        final String token = getValidToken();

        final var emailContent = new ManagerEmailContent(
            recipients,
            from,
            subject,
            body,
            true,
            List.of(),
            "buddy"
        );

        final var gatewayRequest = new ManagerGatewayRequest<>(
            managerApiProperties.appId(),
            "/api/v1/emails",
            "POST",
            emailContent
        );

        apiClientExecutor.execute(
            INTEGRATION_NAME,
            OperationSafety.NON_IDEMPOTENT,
            () -> managerClient.sendNotification(
                "Bearer " + token,
                gatewayRequest
            )
        );

        log.info("Email dispatch instruction accepted by Manager API gateway");
    }

    private void fallbackSendEmailNotification(final List<String> recipients,
                                               final String from,
                                               final String subject,
                                               final String body,
                                               final Throwable throwable) {
        throw integrationFallback.handle(INTEGRATION_NAME, throwable);
    }

    private Optional<String> findTokenInCache() {
        return Optional.ofNullable(redisTemplate.opsForValue().get(MANAGER_API_TOKEN_CACHE_KEY));
    }

    private String authenticateAndCacheToken() {
        log.info("Manager API token not in cache or expired. Fetching a new one.");

        final var request = new ManagerAuthRequest(
            managerApiProperties.username(),
            managerApiProperties.password(),
            false
        );

        ManagerAuthResponse response = apiClientExecutor.execute(
            INTEGRATION_NAME,
            OperationSafety.IDEMPOTENT,
            () -> managerClient.login(
                request,
                managerApiProperties.userAgent(),
                managerApiProperties.ipAddress()
            )
        );

        String newToken = response.token();
        long expiresInMillis = response.expiresIn();

        if (newToken != null && expiresInMillis > 0) {
            redisTemplate.opsForValue().set(
                MANAGER_API_TOKEN_CACHE_KEY,
                newToken,
                Duration.ofMillis(expiresInMillis)
            );
            log.info(
                "Successfully authenticated with Manager API and cached the new token in Redis."
            );
        }
        return newToken;
    }
}
