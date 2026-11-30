package com.buddy.api.web.authentication.controllers;

import com.buddy.api.commons.exceptions.AuthenticationException;
import com.buddy.api.domains.authentication.services.AuthService;
import com.buddy.api.web.authentication.mappers.AuthenticationMapper;
import com.buddy.api.web.authentication.responses.CurrentAccountResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class CurrentAccountController implements CurrentAccountControllerDoc {

    private final AuthService authService;
    private final AuthenticationMapper mapper;

    @Override
    @GetMapping("/me")
    @ResponseStatus(HttpStatus.OK)
    public CurrentAccountResponse getCurrentAccount(
        @AuthenticationPrincipal final UserDetails userDetails
    ) {
        // The route stays under the /v1/auth/** permitAll: with .authenticated() Spring would
        // answer 403 without CORS headers, because the CorsFilter runs after the security chain.
        if (userDetails == null) {
            throw new AuthenticationException(
                "Access token is missing, invalid or expired",
                "access-token"
            );
        }

        return mapper.toCurrentAccountResponse(
            authService.getCurrentAccount(userDetails.getUsername())
        );
    }
}
