package com.buddy.api.web.shelter.controllers;

import com.buddy.api.commons.configurations.cache.annotations.RateLimited;
import com.buddy.api.domains.shelter.services.CreateShelter;
import com.buddy.api.web.defaultresponses.CreatedSuccessResponse;
import com.buddy.api.web.shelter.mappers.ShelterMapperRequest;
import com.buddy.api.web.shelter.requests.ShelterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/shelters")
@RequiredArgsConstructor
@Tag(name = "Shelter", description = "Endpoint related to shelter registration")
public class CreateShelterController {

    private final CreateShelter service;
    private final ShelterMapperRequest mapperRequest;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Register shelter",
        description = "Register shelter with their appropriate information"
    )
    @PreAuthorize("hasAuthority('SCOPE_VERIFIED')")
    @RateLimited(
        useIp = true,
        userKey = RateLimited.UserKey.AUTHENTICATED_USER,
        operation = "createShelter",
        limitMessage =
            "Too many shelter registration requests. Please wait a minute before trying again."
    )
    public CreatedSuccessResponse registration(
        @RequestBody @Valid final ShelterRequest shelterRequest) {
        service.create(mapperRequest.mapToDto(shelterRequest));
        return new CreatedSuccessResponse();
    }
}


