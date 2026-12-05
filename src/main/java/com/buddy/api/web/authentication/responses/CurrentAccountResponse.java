package com.buddy.api.web.authentication.responses;

import java.util.List;
import java.util.UUID;

public record CurrentAccountResponse(UUID accountId,
                                     String email,
                                     Boolean isVerified,
                                     List<ProfileResponse> profiles
) { }
