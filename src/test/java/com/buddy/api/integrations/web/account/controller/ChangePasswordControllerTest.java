package com.buddy.api.integrations.web.account.controller;

import static com.buddy.api.customverifications.CustomErrorVerifications.expectBadRequestFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectNotFoundFrom;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.commons.configurations.cache.ForgotPasswordTokenManager;
import com.buddy.api.commons.configurations.security.jwt.TokenBlocklistService;
import com.buddy.api.components.AccountComponent.AuthenticatedTestUser;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.domains.audit.entities.SecurityAuditEventEntity;
import com.buddy.api.domains.audit.enums.SecurityEventType;
import com.buddy.api.integrations.IntegrationTestAbstract;
import com.buddy.api.web.accounts.requests.ChangePasswordRequest;
import com.buddy.api.web.accounts.requests.ResetPasswordRequest;
import com.buddy.api.web.authentication.requests.AuthRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.github.tomakehurst.wiremock.client.WireMock;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@DisplayName("Change Password Controller Tests")
@ActiveProfiles("test")
class ChangePasswordControllerTest extends IntegrationTestAbstract {

    private static final String CHANGE_PASSWORD_URL = "/v1/accounts/password";
    private static final String RESET_PASSWORD_URL = "/v1/accounts/password/reset";

    @Autowired
    private TokenBlocklistService tokenBlocklistService;

    @MockitoSpyBean
    private ForgotPasswordTokenManager forgotPasswordTokenManager;

    private AuthenticatedTestUser testUser;

    @BeforeEach
    void setup() {
        testUser = accountComponent.createAndAuthenticateUser();
    }

    @Nested
    @DisplayName("PATCH /v1/accounts/password")
    class ChangePasswordTests {

        @Test
        @DisplayName("Should return 200 OK and change password successfully")
        void shouldChangePasswordSuccessfully() throws Exception {
            WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
            WireMock.setScenarioState("MANAGER_PASSWORD_CHANGED_EMAIL_SCENARIO", "SUCCESS_STATE");

            String newPassword = RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!";
            ChangePasswordRequest request = new ChangePasswordRequest(
                testUser.plainPassword(),
                newPassword
            );

            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

            AccountEntity updatedAccount = accountRepository
                .findById(testUser.account().getAccountId()).orElseThrow();
            assertThat(passwordEncoder.matches(newPassword, updatedAccount.getPassword())).isTrue();
            String key = "jwt:revoke_all:" + testUser.account().getEmail().value();
            assertThat(redisTemplate.hasKey(key)).isTrue();

            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

            List<SecurityAuditEventEntity> auditEvents = securityAuditEventRepository.findAll()
                .stream()
                .filter(event -> event.getAccountId().equals(testUser.account().getAccountId()))
                .toList();
            assertThat(auditEvents).hasSize(1);
            assertThat(auditEvents.getFirst().getEventType())
                .isEqualTo(SecurityEventType.PASSWORD_CHANGED);

            AuthRequest loginRequest = AuthRequest.builder()
                .email(testUser.account().getEmail().value())
                .password(newPassword)
                .build();
            String loginBody = mockMvc.perform(post(AUTH_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
            JsonNode loginJson = objectMapper.readTree(loginBody);
            String newAccessToken = loginJson.get("accessToken").asText();

            ChangePasswordRequest verifyTokenRequest = new ChangePasswordRequest(
                "WrongCurrentPassword1!",
                RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"
            );
            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + newAccessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(verifyTokenRequest)))
                .andExpect(status().isBadRequest());

            waitUntilWireMockReceives(1);
        }

        @Test
        @DisplayName("Should reject a reset link issued before the password was changed")
        void shouldRejectResetLinkIssuedBeforePasswordChange() throws Exception {
            WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
            WireMock.setScenarioState("MANAGER_PASSWORD_CHANGED_EMAIL_SCENARIO", "SUCCESS_STATE");

            String resetToken = forgotPasswordTokenManager.generateAndStoreToken(
                testUser.account().getEmail().value());
            String newPassword = RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!";
            ChangePasswordRequest request = new ChangePasswordRequest(
                testUser.plainPassword(),
                newPassword
            );

            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

            expectNotFoundFrom(
                mockMvc.perform(post(RESET_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new ResetPasswordRequest(
                        resetToken,
                        RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"))))
            ).forField("token", "Invalid or expired reset token");

            AccountEntity updatedAccount = accountRepository
                .findById(testUser.account().getAccountId()).orElseThrow();
            assertThat(passwordEncoder.matches(newPassword, updatedAccount.getPassword())).isTrue();
            waitUntilWireMockReceives(1);
        }

        @Test
        @DisplayName("Should audit and notify the password change when reset link eviction fails")
        void shouldAuditAndNotifyWhenResetLinkEvictionFails() throws Exception {
            WireMock.setScenarioState("MANAGER_AUTH_SCENARIO", "SUCCESS_STATE");
            WireMock.setScenarioState("MANAGER_PASSWORD_CHANGED_EMAIL_SCENARIO", "SUCCESS_STATE");

            String email = testUser.account().getEmail().value();
            doThrow(new RedisConnectionFailureException("Redis unavailable"))
                .when(forgotPasswordTokenManager).invalidateAllTokens(email);
            ChangePasswordRequest request = new ChangePasswordRequest(
                testUser.plainPassword(),
                RandomStringUtils.secure().nextAlphanumeric(10) + "aA1!"
            );

            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

            assertThat(securityAuditEventRepository.findAll())
                .filteredOn(event -> event.getAccountId()
                    .equals(testUser.account().getAccountId()))
                .extracting(SecurityAuditEventEntity::getEventType)
                .containsExactly(SecurityEventType.PASSWORD_CHANGED);
            waitUntilWireMockReceives(1);
            Mockito.verify(forgotPasswordTokenManager, times(3)).invalidateAllTokens(email);
        }

        @Test
        @DisplayName("Should return 400 Bad Request when current password does not match")
        void shouldReturnBadRequestWhenCurrentPasswordIsInvalid() throws Exception {
            ChangePasswordRequest request = new ChangePasswordRequest(
                RandomStringUtils.secure().nextAlphanumeric(10) + "A1!",
                RandomStringUtils.secure().nextAlphanumeric(10) + "A1!"
            );

            expectBadRequestFrom(
                mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
            ).forField("currentPassword", "Invalid current password");
        }

        @Test
        @DisplayName("Should return 400 Bad Request when new password is weak")
        void shouldReturnBadRequestWhenNewPasswordIsWeak() throws Exception {
            String weakPassword = RandomStringUtils.secure().nextAlphabetic(6)
                .toLowerCase(Locale.ROOT);
            ChangePasswordRequest request = new ChangePasswordRequest(
                testUser.plainPassword(),
                weakPassword
            );

            expectBadRequestFrom(
                mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .header(AUTHORIZATION, BEARER + testUser.jwt())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
            ).forField("newPassword",
                "New password must contain uppercase, lowercase, number, and special character");
        }

        @Test
        @DisplayName("Should return 401 Unauthorized when token is missing")
        void shouldReturnUnauthorizedWhenTokenIsMissing() throws Exception {
            ChangePasswordRequest request = new ChangePasswordRequest(
                testUser.plainPassword(),
                "NewPassword123!"
            );

            mockMvc.perform(patch(CHANGE_PASSWORD_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
        }
    }

    private void waitUntilWireMockReceives(final int expectedCount) {
        await()
            .atMost(5, TimeUnit.SECONDS)
            .pollInterval(100, TimeUnit.MILLISECONDS)
            .untilAsserted(() ->
                verify(expectedCount, postRequestedFor(urlEqualTo(MANAGER_NOTIFICATION_API_URL)))
            );
    }
}
