package com.buddy.api.web.pets.requests;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Schema(description = "Search criteria for filtering pets")
public record PetSearchCriteriaRequest(
    @Schema(description = "Pet ID", example = "123e4567-e89b-12d3-a456-426614174000",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable UUID id,

    @Schema(description = "Shelter ID", example = "123e4567-e89b-12d3-a456-426614174001",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable UUID shelterId,

    @Schema(description = "Name of the pet", example = "Buddy",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String name,

    @Schema(description = "Species of the pet",
        example = "Cachorro, Gato, Pássaro, Peixe, Réptil",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String species,

    @Schema(description = "Gender of the pet", example = "Macho, Fêmea",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String gender,

    @Schema(description = "Age range of the pet",
        example = "0-1 ano, 1-2 anos, 2-3 anos, 3-5 anos, 5-10 anos, 10+ anos",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String ageRange,

    @Schema(description = "Birth date of the pet", example = "2021-01-01",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable LocalDate birthDate,

    @Schema(description = "Location of the pet", example = "Maceió, Alagoas",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String location,

    @Schema(description = "Weight range of the pet",
        example = "0-5 kg, 5-10 kg, 10-20 kg, 20-30 kg, 30+ kg",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String weightRange,

    @Schema(description = "Description of the pet", example = "A friendly dog",
        types = {PetSearchCriteriaRequest.TYPE_STRING, PetSearchCriteriaRequest.TYPE_NULL})
    @Nullable String description
) {
    private static final String TYPE_STRING = "string";
    private static final String TYPE_NULL = "null";
}
