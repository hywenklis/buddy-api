package com.buddy.api.web.pets.controllers;

import com.buddy.api.commons.configurations.cache.annotations.RateLimited;
import com.buddy.api.domains.pet.dtos.PetDto;
import com.buddy.api.domains.pet.services.CreatePet;
import com.buddy.api.web.defaultresponses.CreatedSuccessResponse;
import com.buddy.api.web.pets.mappers.PetMapperRequest;
import com.buddy.api.web.pets.requests.PetRequest;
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
@RequestMapping("/v1/pets")
@RequiredArgsConstructor
public class CreatePetController implements CreatePetControllerDoc {

    private final CreatePet service;
    private final PetMapperRequest mapperRequest;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('SHELTER') and hasAuthority('SCOPE_VERIFIED')")
    @RateLimited(
        useIp = true,
        userKey = RateLimited.UserKey.AUTHENTICATED_USER,
        operation = "createPet",
        limitMessage =
            "Too many pet registration requests. Please wait a minute before trying again."
    )
    public CreatedSuccessResponse registration(@RequestBody @Valid final PetRequest petRequest) {
        PetDto petDto = mapperRequest.mapToDto(petRequest);
        service.create(petDto);
        return new CreatedSuccessResponse();
    }
}


