package com.buddy.api.domains.shelter.services.impl;

import com.buddy.api.commons.exceptions.NotFoundException;
import com.buddy.api.domains.shelter.dtos.ShelterDto;
import com.buddy.api.domains.shelter.entities.ShelterEntity;
import com.buddy.api.domains.shelter.mappers.ShelterDomainMapper;
import com.buddy.api.domains.shelter.repositories.ShelterRepository;
import com.buddy.api.domains.shelter.services.FindShelter;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindShelterImpl implements FindShelter {

    private static final String SHELTER_ID_FIELD = "shelterId";
    private static final String SHELTER_NOT_FOUND_MSG = "Shelter not found";

    private final ShelterRepository shelterRepository;
    private final ShelterDomainMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public Optional<ShelterDto> findShelterByCpfResponsible(final String cpfResponsible) {
        return shelterRepository.findShelterByCpfResponsible(cpfResponsible).map(mapper::mapToDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ShelterDto> findShelterByEmail(final String email) {
        return shelterRepository.findByEmail(email).map(mapper::mapToDto);
    }

    @Override
    @Transactional(readOnly = true)
    public ShelterEntity findById(final UUID shelterId) {
        if (shelterId == null) {
            throw new NotFoundException(SHELTER_ID_FIELD, SHELTER_NOT_FOUND_MSG);
        }
        return shelterRepository.findById(shelterId)
            .orElseThrow(() -> new NotFoundException(SHELTER_ID_FIELD, SHELTER_NOT_FOUND_MSG));
    }
}
