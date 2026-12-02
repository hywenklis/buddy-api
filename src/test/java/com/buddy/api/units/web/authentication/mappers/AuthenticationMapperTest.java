package com.buddy.api.units.web.authentication.mappers;

import static com.buddy.api.utils.RandomEmailUtils.generateValidEmail;
import static org.assertj.core.api.Assertions.assertThat;

import com.buddy.api.builders.profile.ProfileBuilder;
import com.buddy.api.domains.authentication.dtos.CurrentAccountDto;
import com.buddy.api.domains.profile.enums.ProfileTypeEnum;
import com.buddy.api.web.authentication.mappers.AuthenticationMapper;
import com.buddy.api.web.authentication.mappers.AuthenticationMapperImpl;
import com.buddy.api.web.authentication.responses.CurrentAccountResponse;
import com.buddy.api.web.authentication.responses.ProfileResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("AuthenticationMapper (Unit Tests)")
class AuthenticationMapperTest {

    private AuthenticationMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new AuthenticationMapperImpl();
    }

    @Test
    @DisplayName("Should map CurrentAccountDto to CurrentAccountResponse")
    void should_map_current_account_dto_to_response() {
        final var accountId = UUID.randomUUID();
        final var email = generateValidEmail();
        final var userProfile = ProfileBuilder.profileDto()
            .profileType(ProfileTypeEnum.USER)
            .isDeleted(false)
            .build();
        final var shelterProfile = ProfileBuilder.profileDto()
            .profileType(ProfileTypeEnum.SHELTER)
            .isDeleted(false)
            .build();
        final var dto = new CurrentAccountDto(
            accountId,
            email,
            true,
            List.of(userProfile, shelterProfile)
        );

        final var response = mapper.toCurrentAccountResponse(dto);

        assertThat(response).isEqualTo(new CurrentAccountResponse(
            accountId,
            email,
            true,
            List.of(
                new ProfileResponse(
                    userProfile.name(),
                    userProfile.description(),
                    ProfileTypeEnum.USER.name()
                ),
                new ProfileResponse(
                    shelterProfile.name(),
                    shelterProfile.description(),
                    ProfileTypeEnum.SHELTER.name()
                )
            )
        ));
    }

    @Test
    @DisplayName("Should return null when CurrentAccountDto is null")
    void should_return_null_when_dto_is_null() {
        assertThat(mapper.toCurrentAccountResponse(null)).isNull();
    }
}
