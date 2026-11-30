package com.buddy.api.domains.authentication.dtos;

import com.buddy.api.domains.profile.dtos.ProfileDto;
import java.util.List;
import java.util.UUID;

public record CurrentAccountDto(
    UUID accountId,
    String email,
    List<ProfileDto> profiles
) { }
