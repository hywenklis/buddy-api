package com.buddy.api.domains.authentication.services.impl;

import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.ADMIN;

import com.buddy.api.commons.exceptions.AccountUnavailableException;
import com.buddy.api.commons.exceptions.AuthenticationException;
import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.domains.authentication.dtos.CurrentAccountDto;
import com.buddy.api.domains.authentication.services.CurrentAccountService;
import com.buddy.api.domains.profile.dtos.ProfileDto;
import com.buddy.api.domains.profile.services.FindProfile;
import com.buddy.api.domains.valueobjects.EmailAddress;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CurrentAccountServiceImpl implements CurrentAccountService {

    private static final String VERIFIED_AUTHORITY = "SCOPE_VERIFIED";

    private final FindProfile findProfile;

    @Override
    @Transactional(readOnly = true)
    public CurrentAccountDto getCurrentAccount(final AuthenticatedUser user) {
        if (user == null) {
            throw new AuthenticationException(
                "Access token is missing, invalid or expired",
                "access-token"
            );
        }

        if (user.isBlocked() || user.isDeleted()) {
            throw new AccountUnavailableException("credentials", "Account is not available");
        }

        return new CurrentAccountDto(
            user.getAccountId(),
            user.getEmail(),
            isVerified(user),
            fetchAndFilterProfiles(user.getEmail())
        );
    }

    private boolean isVerified(final AuthenticatedUser user) {
        return user.getAuthorities().stream()
            .anyMatch(authority -> VERIFIED_AUTHORITY.equals(authority.getAuthority()));
    }

    private List<ProfileDto> fetchAndFilterProfiles(final String email) {
        return findProfile.findByAccountEmail(new EmailAddress(email)).stream()
            .filter(profile -> !profile.isDeleted())
            .filter(profile -> !profile.profileType().equals(ADMIN))
            .toList();
    }
}
