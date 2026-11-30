package com.buddy.api.domains.authentication.services;

import com.buddy.api.domains.authentication.dtos.AuthDto;
import com.buddy.api.domains.authentication.dtos.CurrentAccountDto;
import jakarta.servlet.http.HttpServletRequest;

public interface AuthService {
    AuthDto authenticate(AuthDto authDto);

    AuthDto refreshToken(HttpServletRequest request);

    void logout(String token);

    void logoutComplete(HttpServletRequest request);

    CurrentAccountDto getCurrentAccount(String email);
}
