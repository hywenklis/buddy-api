package com.buddy.api.integrations.clients.manager;

import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.request.ManagerGatewayRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ManagerResilientOperations {

    private static final String INTEGRATION_NAME = "manager-api";
    private static final String LOGIN_INSTANCE = "managerApiLogin";
    private static final String GATEWAY_INSTANCE = "managerApi";

    private final ManagerClient managerClient;
    private final ApiClientExecutor apiClientExecutor;
    private final ExternalIntegrationFallback integrationFallback;

    @Retry(name = LOGIN_INSTANCE)
    @CircuitBreaker(name = LOGIN_INSTANCE, fallbackMethod = "fallbackLogin")
    public ManagerAuthResponse login(final ManagerAuthRequest request,
                                     final String userAgent,
                                     final String ipAddress) {
        return apiClientExecutor.execute(
            INTEGRATION_NAME,
            OperationSafety.IDEMPOTENT,
            () -> managerClient.login(request, userAgent, ipAddress));
    }

    @Retry(name = GATEWAY_INSTANCE)
    @CircuitBreaker(name = GATEWAY_INSTANCE, fallbackMethod = "fallbackSendNotification")
    public void sendNotification(final String token,
                                 final ManagerGatewayRequest<?> gatewayRequest) {
        apiClientExecutor.execute(
            INTEGRATION_NAME,
            OperationSafety.NON_IDEMPOTENT,
            () -> managerClient.sendNotification("Bearer " + token, gatewayRequest));
    }

    private ManagerAuthResponse fallbackLogin(final ManagerAuthRequest request,
                                              final String userAgent,
                                              final String ipAddress,
                                              final Throwable throwable) {
        throw integrationFallback.handle(INTEGRATION_NAME, throwable);
    }

    private void fallbackSendNotification(final String token,
                                          final ManagerGatewayRequest<?> gatewayRequest,
                                          final Throwable throwable) {
        throw integrationFallback.handle(INTEGRATION_NAME, throwable);
    }
}
