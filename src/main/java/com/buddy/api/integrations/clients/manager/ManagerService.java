package com.buddy.api.integrations.clients.manager;

import com.buddy.api.commons.configurations.cache.CacheKeys;
import com.buddy.api.commons.configurations.properties.ManagerApiProperties;
import com.buddy.api.commons.exceptions.ManagerApiException;
import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.executor.ManagerApiOperation;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.request.ManagerEmailContent;
import com.buddy.api.integrations.clients.manager.request.ManagerGatewayRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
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
            ManagerApiOperation.EMAIL_NOTIFICATION,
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
        throw fallbackFailure(ManagerApiOperation.EMAIL_NOTIFICATION, throwable);
    }

    private RuntimeException fallbackFailure(final ManagerApiOperation operation,
                                             final Throwable throwable) {
        if (throwable instanceof CallNotPermittedException) {
            log.warn("Manager API circuit breaker is open operation={} status={}",
                operation, HttpStatus.SERVICE_UNAVAILABLE.value());
            return new ManagerApiException(
                "Manager API circuit breaker is open",
                "integration.circuit-open",
                HttpStatus.SERVICE_UNAVAILABLE,
                throwable
            );
        }
        if (throwable instanceof ManagerApiException managerApiException) {
            log.warn("Manager API operation failed operation={} status={} exceptionType={}",
                operation,
                managerApiException.getHttpStatus().value(),
                throwable.getClass().getSimpleName());
            return managerApiException;
        }
        log.warn("Manager API operation failed operation={} exceptionType={}",
            operation, throwable.getClass().getSimpleName());
        if (throwable instanceof RuntimeException runtimeException) {
            return runtimeException;
        }
        return new ManagerApiException(
            "Manager API operation failed",
            "integration.unexpected",
            HttpStatus.INTERNAL_SERVER_ERROR,
            throwable
        );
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
            ManagerApiOperation.LOGIN,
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
