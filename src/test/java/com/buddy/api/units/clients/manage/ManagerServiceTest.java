package com.buddy.api.units.clients.manage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.properties.ManagerApiProperties;
import com.buddy.api.integrations.clients.manager.ManagerResilientOperations;
import com.buddy.api.integrations.clients.manager.ManagerService;
import com.buddy.api.integrations.clients.manager.request.ManagerAuthRequest;
import com.buddy.api.integrations.clients.manager.request.ManagerEmailContent;
import com.buddy.api.integrations.clients.manager.request.ManagerGatewayRequest;
import com.buddy.api.integrations.clients.manager.response.ManagerAuthResponse;
import com.buddy.api.units.UnitTestAbstract;
import java.time.Duration;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@DisplayName("Unit Tests for ManagerService")
class ManagerServiceTest extends UnitTestAbstract {

    private static final String CACHE_KEY = "buddy-api:manager-token";

    @Mock
    private ManagerApiProperties managerApiProperties;

    @Mock
    private ManagerResilientOperations resilientOperations;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @InjectMocks
    private ManagerService managerService;

    @BeforeEach
    void setup() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Nested
    @DisplayName("Cache Logic Scenarios")
    class CacheLogicScenarios {

        @Test
        @DisplayName(
            "Given a token exists in cache, "
                + "when getting a token, "
                + "then it should return the cached token"
        )
        void givenTokenInCache_whenGetValidToken_thenReturnsCachedToken() {
            final var cachedToken = UUID.randomUUID().toString();
            givenTokenExistsInCache(cachedToken);

            final var resultToken = managerService.getValidToken();

            assertThat(resultToken).isEqualTo(cachedToken);
            thenAssertNoApiCallWasMade();
        }

        @Test
        @DisplayName(
            "Given the cache is empty,"
                + " when getting a token, "
                + "then it should authenticate and cache the new token"
        )
        void givenCacheIsEmpty_whenGetValidToken_thenCallsLoginAndCachesResult() {
            final var expectedUsername = UUID.randomUUID().toString();
            final var expectedPassword = UUID.randomUUID().toString();
            final var expectedUserAgent = UUID.randomUUID().toString();
            final var expectedIpAddress = UUID.randomUUID().toString();
            final var authResponse = buildValidAuthResponse();

            givenCacheIsEmpty();
            when(managerApiProperties.username()).thenReturn(expectedUsername);
            when(managerApiProperties.password()).thenReturn(expectedPassword);
            when(managerApiProperties.userAgent()).thenReturn(expectedUserAgent);
            when(managerApiProperties.ipAddress()).thenReturn(expectedIpAddress);

            when(resilientOperations.login(any(ManagerAuthRequest.class),
                eq(expectedUserAgent),
                eq(expectedIpAddress)))
                .thenReturn(authResponse);

            final var resultToken = managerService.getValidToken();

            assertThat(resultToken).isEqualTo(authResponse.token());
            thenAssertNewTokenWasCached(authResponse.token(), authResponse.expiresIn());

            final var requestCaptor = ArgumentCaptor.forClass(ManagerAuthRequest.class);
            verify(resilientOperations, times(1))
                .login(requestCaptor.capture(), eq(expectedUserAgent), eq(expectedIpAddress));

            ManagerAuthRequest capturedRequest = requestCaptor.getValue();
            assertThat(capturedRequest.username()).isEqualTo(expectedUsername);
            assertThat(capturedRequest.password()).isEqualTo(expectedPassword);
            assertThat(capturedRequest.encryptedPassword()).isFalse();
        }

        @Test
        @DisplayName(
            "Given a thread is authenticating,"
                + " when another thread requests token,"
                + " then it should use the value from the first thread"
        )
        void givenThreadIsAuthenticating_whenAnotherThreadRequestsToken_thenItUsesCachedValue() {
            final var newToken = UUID.randomUUID().toString();
            givenCacheIsPopulatedDuringLock(newToken);

            final var resultToken = managerService.getValidToken();

            assertThat(resultToken).isEqualTo(newToken);
            thenAssertNoApiCallWasMade();
        }
    }

    @Nested
    @DisplayName("API Failure Scenarios")
    class FailureScenarios {

        @Test
        @DisplayName(
            "Given authentication returns a null token, "
                + "when getting a token, "
                + "then it should return null"
        )
        void givenAuthReturnsNullToken_whenGetValidToken_thenReturnsNull() {
            final var responseWithNullToken =
                ManagerAuthResponse.builder().token(null).expiresIn(3600L).build();
            setupAuthenticationFlow(responseWithNullToken);

            final var resultToken = managerService.getValidToken();

            assertThat(resultToken).isNull();
            thenAssertNothingWasCached();
        }

        @Test
        @DisplayName(
            "Given the resilient login throws an exception, "
                + "when getting a token, "
                + "then it should propagate the exception"
        )
        void givenResilientLoginThrowsException_whenGetValidToken_thenPropagatesException() {
            final var expectedException = new RuntimeException("API is down");
            givenCacheIsEmpty();
            when(resilientOperations.login(any(ManagerAuthRequest.class), any(), any()))
                .thenThrow(expectedException);

            assertThatThrownBy(() -> managerService.getValidToken())
                .isInstanceOf(RuntimeException.class)
                .isEqualTo(expectedException);
        }

        @Test
        @DisplayName(
            "Given auth returns an invalid expiration, "
                + "when getting token, "
                + "then it should return token but not cache it")
        void givenAuthReturnsInvalidExpiration_whenGetValidToken_thenReturnsTokenButDoesNotCache() {
            final var responseWithInvalidExp = ManagerAuthResponse.builder()
                .token(UUID.randomUUID().toString())
                .expiresIn(0L)
                .build();

            setupAuthenticationFlow(responseWithInvalidExp);

            final var resultToken = managerService.getValidToken();

            assertThat(resultToken).isEqualTo(responseWithInvalidExp.token());
            thenAssertNothingWasCached();
        }
    }

    @Test
    @DisplayName("Given a cached token, when sending email, then it should use the gateway")
    void givenCachedToken_whenSendEmailNotification_thenUsesGateway() {
        givenTokenExistsInCache("cached-token");
        when(managerApiProperties.appId()).thenReturn("buddy-app");

        managerService.sendEmailNotification(
            List.of("recipient@example.com"), "no-reply@example.com", "Subject", "<p>Body</p>");

        final var requestCaptor = ArgumentCaptor.forClass(ManagerGatewayRequest.class);
        verify(resilientOperations, times(1))
            .sendNotification(eq("cached-token"), requestCaptor.capture());
        final ManagerGatewayRequest<?> gatewayRequest = requestCaptor.getValue();
        assertThat(gatewayRequest.appId()).isEqualTo("buddy-app");
        assertThat(gatewayRequest.path()).isEqualTo("/api/v1/emails");
        assertThat(gatewayRequest.httpMethod()).isEqualTo("POST");
        final var content = (ManagerEmailContent) gatewayRequest.content();
        assertThat(content.recipients()).containsExactly("recipient@example.com");
        assertThat(content.subject()).isEqualTo("Subject");
        verify(resilientOperations, never()).login(any(), any(), any());
    }

    private void givenTokenExistsInCache(final String token) {
        when(valueOperations.get(CACHE_KEY)).thenReturn(token);
    }

    private void givenCacheIsEmpty() {
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
    }

    private void givenCacheIsPopulatedDuringLock(final String newToken) {
        when(valueOperations.get(CACHE_KEY))
            .thenReturn(null)
            .thenReturn(newToken);
    }

    private void setupAuthenticationFlow(final ManagerAuthResponse responseToReturn) {
        final var authRequest = buildValidAuthRequest();
        givenCacheIsEmpty();

        when(managerApiProperties.username()).thenReturn(authRequest.username());
        when(managerApiProperties.password()).thenReturn(authRequest.password());
        when(managerApiProperties.userAgent()).thenReturn(UUID.randomUUID().toString());
        when(managerApiProperties.ipAddress()).thenReturn(UUID.randomUUID().toString());

        when(resilientOperations.login(
            authRequest,
            managerApiProperties.userAgent(),
            managerApiProperties.ipAddress())
        ).thenReturn(responseToReturn);
    }

    private ManagerAuthResponse buildValidAuthResponse() {
        return ManagerAuthResponse.builder()
            .token(UUID.randomUUID().toString())
            .expiresIn(3600000L)
            .build();
    }

    private ManagerAuthRequest buildValidAuthRequest() {
        return ManagerAuthRequest.builder()
            .username(UUID.randomUUID().toString())
            .password(UUID.randomUUID().toString())
            .encryptedPassword(false)
            .build();
    }

    private void thenAssertNoApiCallWasMade() {
        verify(resilientOperations, never()).login(any(), any(), any());
    }

    private void thenAssertNothingWasCached() {
        verify(valueOperations, never())
            .set(anyString(), anyString(), any(Duration.class));
    }

    private void thenAssertNewTokenWasCached(final String expectedToken,
                                             final long expectedExpiration) {
        ArgumentCaptor<Duration> expirationCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOperations, times(1)).set(
            eq(CACHE_KEY),
            eq(expectedToken),
            expirationCaptor.capture()
        );
        assertThat(expirationCaptor.getValue()).isEqualTo(Duration.ofMillis(expectedExpiration));
    }
}