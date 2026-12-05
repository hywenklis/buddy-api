package com.buddy.api.domains.authentication.services;

import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.domains.authentication.dtos.CurrentAccountDto;

public interface CurrentAccountService {

    CurrentAccountDto getCurrentAccount(AuthenticatedUser user);
}
