package com.buddy.api.domains.shelter.services;

import com.buddy.api.domains.shelter.dtos.ShelterDto;
import com.buddy.api.domains.shelter.entities.ShelterEntity;
import java.util.Optional;
import java.util.UUID;

public interface FindShelter {
    Optional<ShelterDto> findShelterByCpfResponsible(String cpfResponsible);

    Optional<ShelterDto> findShelterByEmail(String email);

    ShelterEntity findById(UUID shelterId);
}
