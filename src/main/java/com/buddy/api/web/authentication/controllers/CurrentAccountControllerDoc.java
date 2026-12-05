package com.buddy.api.web.authentication.controllers;

import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.web.advice.error.ErrorResponse;
import com.buddy.api.web.authentication.responses.CurrentAccountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;

@Tag(name = "Authentication", description = "Endpoints for user authentication and token refresh")
public interface CurrentAccountControllerDoc {

    @Operation(
        summary = "Get the authenticated account",
        description = "Returns the account identified by the access token, whether it is "
            + "verified (isVerified) and its profiles, with the same profile filter as the login "
            + "(deleted and ADMIN profiles are omitted). "
            + "The account is never taken from request parameters.",
        security = {
            @SecurityRequirement(name = "cookieAuth"),
            @SecurityRequirement(name = "bearerAuth")
        }
    )
    @ApiResponses(value = {
        @ApiResponse(
            responseCode = "200",
            description = "Authenticated account returned successfully",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = CurrentAccountResponse.class)
            )),
        @ApiResponse(
            responseCode = "401",
            description = "Unauthorized (e.g., missing, invalid, expired or revoked access token)",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            )),
        @ApiResponse(
            responseCode = "403",
            description = "Account is blocked or deleted",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)
            ))})
    CurrentAccountResponse getCurrentAccount(AuthenticatedUser user);
}
