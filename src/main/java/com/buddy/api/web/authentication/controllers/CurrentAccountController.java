package com.buddy.api.web.authentication.controllers;

import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.domains.authentication.services.CurrentAccountService;
import com.buddy.api.web.authentication.mappers.AuthenticationMapper;
import com.buddy.api.web.authentication.responses.CurrentAccountResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class CurrentAccountController implements CurrentAccountControllerDoc {

    private final CurrentAccountService currentAccountService;
    private final AuthenticationMapper mapper;

    @Override
    @GetMapping("/me")
    @ResponseStatus(HttpStatus.OK)
    public CurrentAccountResponse getCurrentAccount(
        @AuthenticationPrincipal final AuthenticatedUser user
    ) {
        return mapper.toCurrentAccountResponse(currentAccountService.getCurrentAccount(user));
    }
}
