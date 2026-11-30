package com.buddy.api.web.authentication.controllers;

import com.buddy.api.web.advice.error.ErrorResponse;
import com.buddy.api.web.authentication.requests.AuthRequest;
import com.buddy.api.web.authentication.responses.AuthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;

@Tag(name = "Authentication", description = "Endpoints for user authentication and token refresh")
public interface AuthControllerDoc {
    @Operation(
        summary = "Authenticate a user",
        description = "Authenticates a user with email and password. "
            + "The access and refresh tokens are sent only in HttpOnly cookies "
            + "(access_token and refresh_token). The response body carries only the profiles."
    )
    @ApiResponses(value = {
        @ApiResponse(
            responseCode = "200",
            description = "User authenticated successfully. "
                + "Tokens are set in the access_token and refresh_token cookies.",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = AuthResponse.class)
            )),
        @ApiResponse(
            responseCode = "400",
            description = "Invalid request (e.g., missing email or password)",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            )),
        @ApiResponse(
            responseCode = "401",
            description = "Unauthorized (e.g., invalid credentials, blocked/deleted account)",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            ))})
    AuthResponse authenticate(
        AuthRequest request,
        HttpServletRequest httpRequest
    );

    @Operation(
        summary = "Refresh authentication token",
        description = "Refreshes the session using a valid refresh token provided in a cookie. "
            + "The new access and refresh tokens are sent only in HttpOnly cookies, "
            + "and the response has no body."
    )
    @ApiResponses(value = {
        @ApiResponse(
            responseCode = "204",
            description = "Token refreshed successfully. "
                + "New tokens are set in the access_token and refresh_token cookies."
        ),
        @ApiResponse(
            responseCode = "401",
            description = "Unauthorized (e.g., missing or invalid refresh token)",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            ))})
    void refreshToken(
        HttpServletRequest request,
        HttpServletResponse response
    );

    @Operation(
        summary = "Logout user",
        description = "Invalidates the current session by revoking both access and refresh tokens "
            + "in the Redis blocklist and clearing the access_token and refresh_token cookies."
    )
    @ApiResponses(value = {
        @ApiResponse(
            responseCode = "204",
            description = "Logged out successfully. Tokens revoked and cookies cleared."
        ),
        @ApiResponse(
            responseCode = "401",
            description = "Unauthorized (e.g., missing access or refresh token, or invalid token)",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            )
        )
    })
    void logout(
        HttpServletRequest request
    );
}
