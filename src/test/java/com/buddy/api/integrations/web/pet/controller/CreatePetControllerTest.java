package com.buddy.api.integrations.web.pet.controller;

import static com.buddy.api.builders.account.AccountBuilder.validAccountEntity;
import static com.buddy.api.builders.pet.PetBuilder.createPetRequest;
import static com.buddy.api.customverifications.CustomCreatedVerifications.expectCreatedFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectBadRequestFrom;
import static com.buddy.api.customverifications.CustomErrorVerifications.expectNotFoundFrom;
import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.SHELTER;
import static com.buddy.api.domains.profile.enums.ProfileTypeEnum.USER;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.buddy.api.builders.pet.PetBuilder;
import com.buddy.api.builders.profile.ProfileBuilder;
import com.buddy.api.commons.configurations.properties.RateLimitProperties;
import com.buddy.api.domains.account.entities.AccountEntity;
import com.buddy.api.integrations.IntegrationTestAbstract;
import java.util.List;
import java.util.UUID;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("POST /v1/pets/register")
class CreatePetControllerTest extends IntegrationTestAbstract {

    private static final String PET_REGISTER_URL = "/v1/pets/register";

    @Autowired
    private RateLimitProperties rateLimitProperties;

    private AccountEntity authenticatedAccount;
    private String accessToken;

    @BeforeEach
    void setUp() {
        authenticatedAccount =
            accountRepository.save(validAccountEntity().isVerified(true).build());

        profileRepository.save(
            ProfileBuilder.profileEntity()
                .account(authenticatedAccount)
                .profileType(SHELTER)
                .build()
        );

        accessToken = jwtUtil.generateAccessToken(
            authenticatedAccount.getEmail().value(),
            List.of("ROLE_" + SHELTER.name(), "SCOPE_VERIFIED")
        );
    }


    @Test
    @DisplayName("Should return 401 Unauthorized when request has no token")
    void should_return_401_when_unauthenticated() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();
        var request = createPetRequest(shelter.getId());

        mockMvc.perform(post(PET_REGISTER_URL)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should return 403 Forbidden when user is not a shelter")
    void should_return_403_when_user_is_not_shelter() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();
        var request = createPetRequest(shelter.getId());

        var adopterAccount =
            accountRepository.save(validAccountEntity().isVerified(true).build());
        profileRepository.save(
            ProfileBuilder.profileEntity()
                .account(adopterAccount)
                .profileType(USER)
                .build()
        );

        String adopterToken = jwtUtil.generateAccessToken(
            adopterAccount.getEmail().value(),
            List.of("ROLE_" + USER.name(), "SCOPE_VERIFIED")
        );

        mockMvc.perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + adopterToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isForbidden());
    }


    @Test
    @DisplayName("Should keep the registration limit of each shelter separate")
    void should_keep_register_rate_limit_per_shelter() throws Exception {
        final var shelter = shelterComponent.createShelterNoPets();
        final var otherAccount =
            accountRepository.save(validAccountEntity().isVerified(true).build());
        profileRepository.save(
            ProfileBuilder.profileEntity()
                .account(otherAccount)
                .profileType(SHELTER)
                .build()
        );
        final var otherToken = jwtUtil.generateAccessToken(
            otherAccount.getEmail().value(),
            List.of("ROLE_" + SHELTER.name(), "SCOPE_VERIFIED")
        );

        for (int attempt = 0; attempt < rateLimitProperties.maxAttempts(); attempt++) {
            mockMvc.perform(post(PET_REGISTER_URL)
                    .header(AUTHORIZATION, BEARER + accessToken)
                    .contentType(APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(createPetRequest(shelter.getId()))))
                .andExpect(status().isCreated());
        }

        mockMvc.perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createPetRequest(shelter.getId()))))
            .andExpect(status().isTooManyRequests());
        mockMvc.perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + otherToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(createPetRequest(shelter.getId()))))
            .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Should register a new pet successfully when authenticated as shelter")
    void register_new_pet_success() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();
        var request = createPetRequest(shelter.getId());

        expectCreatedFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))));
    }

    @Test
    @DisplayName("Should return not found if the shelter id does not exists in the database")
    void should_return_not_found_shelterId_not_exists() throws Exception {
        var request = createPetRequest(UUID.randomUUID());

        expectNotFoundFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("shelterId", "Shelter not found");
    }

    @Test
    @DisplayName("Should return bad request if petName is not filled in")
    void should_return_bad_request_pet_name_not_filled() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();

        var request = PetBuilder.createPetRequest(
            null,
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            Double.valueOf(RandomStringUtils.secure().nextNumeric(1)),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            shelter.getId()
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("name", "Pet name is mandatory");
    }

    @Test
    @DisplayName("Should return bad request if specie name is not filled in")
    void should_return_bad_request_specie_name_not_filled() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();

        var request = PetBuilder.createPetRequest(
            RandomStringUtils.secure().nextAlphabetic(10),
            null,
            RandomStringUtils.secure().nextAlphabetic(10),
            Double.valueOf(RandomStringUtils.secure().nextNumeric(1)),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            shelter.getId()
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("specie", "Pet species is mandatory");
    }

    @Test
    @DisplayName("Should return bad request if gender name is not filled in")
    void should_return_bad_request_sex_name_not_filled() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();

        var request = PetBuilder.createPetRequest(
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            null,
            Double.valueOf(RandomStringUtils.secure().nextNumeric(1)),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            shelter.getId()
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("gender", "Pet gender is mandatory");
    }

    @Test
    @DisplayName("Should return bad request if weight is not filled in")
    void should_return_bad_request_weight_not_filled() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();

        var request = PetBuilder.createPetRequest(
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            null,
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            shelter.getId()
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("weight", "Pet weight is mandatory");
    }

    @Test
    @DisplayName("Should return bad request if description is not filled in")
    void should_return_bad_request_description_not_filled() throws Exception {
        var shelter = shelterComponent.createShelterNoPets();

        var request = PetBuilder.createPetRequest(
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            Double.valueOf(RandomStringUtils.secure().nextNumeric(1)),
            null,
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            shelter.getId()
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("description", "Pet description is mandatory");
    }

    @Test
    @DisplayName("Should return bad request if shelterId is not filled in")
    void should_return_bad_request_shelterId_not_filled() throws Exception {
        var request = PetBuilder.createPetRequest(
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            Double.valueOf(RandomStringUtils.secure().nextNumeric(1)),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            List.of(),
            null
        );

        expectBadRequestFrom(mockMvc
            .perform(post(PET_REGISTER_URL)
                .header(AUTHORIZATION, BEARER + accessToken)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))))
            .forField("shelterId", "Shelter ID is mandatory");
    }
}

