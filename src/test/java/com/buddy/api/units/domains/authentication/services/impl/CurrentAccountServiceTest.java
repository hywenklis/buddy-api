package com.buddy.api.units.domains.authentication.services.impl;

import static com.buddy.api.builders.account.AccountBuilder.validAccountDto;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.buddy.api.builders.profile.ProfileBuilder;
import com.buddy.api.commons.exceptions.AccountUnavailableException;
import com.buddy.api.commons.exceptions.AuthenticationException;
import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.domains.authentication.dtos.CurrentAccountDto;
import com.buddy.api.domains.authentication.services.impl.CurrentAccountServiceImpl;
import com.buddy.api.domains.profile.enums.ProfileTypeEnum;
import com.buddy.api.domains.profile.services.FindProfile;
import com.buddy.api.domains.valueobjects.EmailAddress;
import com.buddy.api.units.UnitTestAbstract;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class CurrentAccountServiceTest extends UnitTestAbstract {

    private static final String VERIFIED_AUTHORITY = "SCOPE_VERIFIED";
    private static final String USER_AUTHORITY = "ROLE_USER";

    @Mock
    private FindProfile findProfile;

    @InjectMocks
    private CurrentAccountServiceImpl currentAccountService;

    @Test
    @DisplayName("Should return the principal account with deleted and ADMIN profiles filtered out")
    void should_return_current_account_with_filtered_profiles() {
        final var user = authenticatedUser(false, false, true,
            List.of(authority(USER_AUTHORITY), authority(VERIFIED_AUTHORITY)));
        final var activeProfile = ProfileBuilder.profileDto().isDeleted(false).build();
        final var adminProfile = ProfileBuilder.profileDto()
            .profileType(ProfileTypeEnum.ADMIN)
            .isDeleted(false)
            .build();
        final var deletedProfile = ProfileBuilder.profileDto().isDeleted(true).build();
        when(findProfile.findByAccountEmail(new EmailAddress(user.getEmail())))
            .thenReturn(List.of(activeProfile, adminProfile, deletedProfile));

        final var result = currentAccountService.getCurrentAccount(user);

        assertThat(result).isEqualTo(new CurrentAccountDto(
            user.getAccountId(),
            user.getEmail(),
            true,
            List.of(activeProfile)
        ));
        verify(findProfile).findByAccountEmail(new EmailAddress(user.getEmail()));
    }

    @Test
    @DisplayName("Should return isVerified false when the principal lacks SCOPE_VERIFIED")
    void should_return_not_verified_without_verified_authority() {
        final var user = authenticatedUser(false, false, false,
            List.of(authority(USER_AUTHORITY)));
        when(findProfile.findByAccountEmail(new EmailAddress(user.getEmail())))
            .thenReturn(List.of());

        final var result = currentAccountService.getCurrentAccount(user);

        assertThat(result.isVerified()).isFalse();
        assertThat(result.profiles()).isEmpty();
    }

    @Test
    @DisplayName("Should throw AccountUnavailableException when the account is blocked")
    void should_throw_account_unavailable_when_account_is_blocked() {
        final var user = authenticatedUser(true, false, true,
            List.of(authority(USER_AUTHORITY), authority(VERIFIED_AUTHORITY)));

        assertThatThrownBy(() -> currentAccountService.getCurrentAccount(user))
            .isInstanceOf(AccountUnavailableException.class)
            .hasMessage("Account is not available")
            .hasFieldOrPropertyWithValue("fieldName", "credentials");
        verifyNoInteractions(findProfile);
    }

    @Test
    @DisplayName("Should throw AccountUnavailableException when the account is deleted")
    void should_throw_account_unavailable_when_account_is_deleted() {
        final var user = authenticatedUser(false, true, true,
            List.of(authority(USER_AUTHORITY), authority(VERIFIED_AUTHORITY)));

        assertThatThrownBy(() -> currentAccountService.getCurrentAccount(user))
            .isInstanceOf(AccountUnavailableException.class)
            .hasMessage("Account is not available")
            .hasFieldOrPropertyWithValue("fieldName", "credentials");
        verifyNoInteractions(findProfile);
    }

    @Test
    @DisplayName("Should throw AuthenticationException when there is no authenticated principal")
    void should_throw_authentication_exception_without_principal() {
        assertThatThrownBy(() -> currentAccountService.getCurrentAccount(null))
            .isInstanceOf(AuthenticationException.class)
            .hasMessage("Access token is missing, invalid or expired")
            .hasFieldOrPropertyWithValue("fieldName", "access-token");
        verifyNoInteractions(findProfile);
    }

    private AuthenticatedUser authenticatedUser(final boolean isBlocked,
                                                final boolean isDeleted,
                                                final boolean isVerified,
                                                final List<GrantedAuthority> authorities) {
        final var account = validAccountDto()
            .accountId(UUID.randomUUID())
            .isBlocked(isBlocked)
            .isDeleted(isDeleted)
            .isVerified(isVerified)
            .build();
        return new AuthenticatedUser(account, authorities);
    }

    private GrantedAuthority authority(final String name) {
        return new SimpleGrantedAuthority(name);
    }
}
