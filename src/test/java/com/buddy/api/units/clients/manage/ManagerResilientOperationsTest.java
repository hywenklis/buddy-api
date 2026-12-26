package com.buddy.api.units.clients.manage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.buddy.api.integrations.clients.configs.executor.ApiClientExecutor;
import com.buddy.api.integrations.clients.configs.resilience.ExternalIntegrationFallback;
import com.buddy.api.integrations.clients.configs.resilience.OperationSafety;
import com.buddy.api.integrations.clients.manager.ManagerClient;
import com.buddy.api.integrations.clients.manager.ManagerResilientOperations;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.request.ManagerGatewayRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import com.buddy.api.units.UnitTestAbstract;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

@DisplayName("Unit Tests for ManagerResilientOperations")
class ManagerResilientOperationsTest extends UnitTestAbstract {

    @Mock
    private ManagerClient managerClient;

    @Mock
    private ApiClientExecutor apiClientExecutor;

    @Mock
    private ExternalIntegrationFallback integrationFallback;

    private ManagerResilientOperations resilientOperations;

    @BeforeEach
    void setup() {
        resilientOperations = new ManagerResilientOperations(
            managerClient, apiClientExecutor, integrationFallback);
        when(apiClientExecutor.execute(eq("manager-api"), any(OperationSafety.class), any()))
            .thenAnswer(invocation -> invocation.<Supplier<?>>getArgument(2).get());
    }

    @Test
    @DisplayName("should login as an idempotent operation")
    void login_whenCalled_shouldUseIdempotentSafety() {
        final var request = new ManagerAuthRequest("user", "password", false);
        final var expected = ManagerAuthResponse.builder().token("token").expiresIn(1000L).build();
        when(managerClient.login(request, "agent", "127.0.0.1")).thenReturn(expected);

        final var response = resilientOperations.login(request, "agent", "127.0.0.1");

        assertThat(response).isEqualTo(expected);
        verify(apiClientExecutor).execute(
            eq("manager-api"), eq(OperationSafety.IDEMPOTENT), any());
    }

    @Test
    @DisplayName("should send notification as a non idempotent operation with bearer token")
    void sendNotification_whenCalled_shouldUseNonIdempotentSafety() {
        final var gatewayRequest = new ManagerGatewayRequest<>(
            "buddy-app", "/api/v1/emails", "POST", "content");

        resilientOperations.sendNotification("token", gatewayRequest);

        verify(managerClient).sendNotification("Bearer token", gatewayRequest);
        verify(apiClientExecutor).execute(
            eq("manager-api"), eq(OperationSafety.NON_IDEMPOTENT), any());
    }
}
