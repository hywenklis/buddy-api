package com.buddy.api.units.domains.services.impl;

import static com.buddy.api.builders.shelter.ShelterBuilder.createShelterDto;
import static com.buddy.api.builders.shelter.ShelterBuilder.createShelterEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.exceptions.NotFoundException;
import com.buddy.api.domains.shelter.mappers.ShelterDomainMapper;
import com.buddy.api.domains.shelter.repositories.ShelterRepository;
import com.buddy.api.domains.shelter.services.impl.FindShelterImpl;
import com.buddy.api.units.UnitTestAbstract;
import java.util.Optional;
import java.util.UUID;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

class FindShelterTest extends UnitTestAbstract {

    @Mock
    private ShelterRepository shelterRepository;

    @Mock
    private ShelterDomainMapper shelterDomainMapper;

    @InjectMocks
    private FindShelterImpl findShelter;

    @Test
    @DisplayName("Should return shelter when found in the database by cpf responsible")
    void should_return_shelter_when_found_in_database_by_cpf_responsible() {
        var cpfResponsible = RandomStringUtils.secure().nextAlphabetic(10);

        var shelterDto = createShelterDto(
            RandomStringUtils.secure().nextAlphabetic(10),
            cpfResponsible,
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            null);

        var shelterEntity = createShelterEntity(shelterDto);

        when(shelterDomainMapper.mapToDto(shelterEntity)).thenReturn(shelterDto);
        when(shelterRepository.findShelterByCpfResponsible(cpfResponsible))
            .thenReturn(Optional.of(shelterEntity));

        var shelterByCpfResponsible = findShelter.findShelterByCpfResponsible(cpfResponsible);

        assertThat(shelterByCpfResponsible).isPresent();
        assertThat(shelterByCpfResponsible.get().id()).isEqualTo(shelterDto.id());
        assertThat(shelterByCpfResponsible.get().nameShelter())
            .isEqualTo(shelterDto.nameShelter());
        assertThat(shelterByCpfResponsible.get().nameResponsible())
            .isEqualTo(shelterDto.nameResponsible());
        assertThat(shelterByCpfResponsible.get().cpfResponsible())
            .isEqualTo(shelterDto.cpfResponsible());
        assertThat(shelterByCpfResponsible.get().email()).isEqualTo(shelterDto.email());
        assertThat(shelterByCpfResponsible.get().address()).isEqualTo(shelterDto.address());
        assertThat(shelterByCpfResponsible.get().phoneNumber()).isEqualTo(shelterDto.phoneNumber());
        assertThat(shelterByCpfResponsible.get().avatar()).isEqualTo(shelterDto.avatar());
        assertThat(shelterByCpfResponsible.get().pets()).isEqualTo(shelterDto.pets());

        verify(shelterRepository, times(1)).findShelterByCpfResponsible(cpfResponsible);
    }

    @Test
    @DisplayName("Should return shelter when found in the database by email")
    void should_return_shelter_when_found_in_database_by_email() {
        var email = RandomStringUtils.secure().nextAlphabetic(10);

        var shelterDto = createShelterDto(
            RandomStringUtils.secure().nextAlphabetic(10),
            email,
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            RandomStringUtils.secure().nextAlphabetic(10),
            null);

        var shelterEntity = createShelterEntity(shelterDto);

        when(shelterDomainMapper.mapToDto(shelterEntity)).thenReturn(shelterDto);
        when(shelterRepository.findByEmail(email)).thenReturn(Optional.of(shelterEntity));

        var shelterByEmail = findShelter.findShelterByEmail(email);

        assertThat(shelterByEmail).isPresent();
        assertThat(shelterByEmail.get().id()).isEqualTo(shelterDto.id());
        assertThat(shelterByEmail.get().nameShelter())
            .isEqualTo(shelterDto.nameShelter());
        assertThat(shelterByEmail.get().nameResponsible())
            .isEqualTo(shelterDto.nameResponsible());
        assertThat(shelterByEmail.get().cpfResponsible())
            .isEqualTo(shelterDto.cpfResponsible());
        assertThat(shelterByEmail.get().email()).isEqualTo(shelterDto.email());
        assertThat(shelterByEmail.get().address()).isEqualTo(shelterDto.address());
        assertThat(shelterByEmail.get().phoneNumber()).isEqualTo(shelterDto.phoneNumber());
        assertThat(shelterByEmail.get().avatar()).isEqualTo(shelterDto.avatar());
        assertThat(shelterByEmail.get().pets()).isEqualTo(shelterDto.pets());

        verify(shelterRepository, times(1)).findByEmail(email);
    }

    @Test
    @DisplayName("Should return empty when shelter not found in the database by cpf responsible")
    void should_return_empty_when_shelter_not_found_in_database_by_cpf_responsible() {
        var cpfResponsible = RandomStringUtils.secure().nextAlphabetic(10);

        when(shelterRepository.findShelterByCpfResponsible(cpfResponsible))
            .thenReturn(Optional.empty());

        var shelter = findShelter.findShelterByCpfResponsible(cpfResponsible);

        assertThat(shelter).isEmpty();

        verify(shelterRepository, times(1)).findShelterByCpfResponsible(cpfResponsible);
    }

    @Test
    @DisplayName("Should return empty when shelter not found in the database by email")
    void should_return_empty_when_shelter_not_found_in_database_by_email() {
        var email = RandomStringUtils.secure().nextAlphabetic(10);

        when(shelterRepository.findByEmail(email)).thenReturn(Optional.empty());

        var shelter = findShelter.findShelterByEmail(email);

        assertThat(shelter).isEmpty();

        verify(shelterRepository, times(1)).findByEmail(email);
    }

    @Test
    @DisplayName("Should return shelter entity when found by id")
    void should_return_shelter_entity_when_found_by_id() {
        final var shelterDto = createShelterDto();
        final var shelterEntity = createShelterEntity(shelterDto);
        final var shelterId = shelterEntity.getId();

        when(shelterRepository.findById(shelterId)).thenReturn(Optional.of(shelterEntity));

        final var result = findShelter.findById(shelterId);

        assertThat(result).isEqualTo(shelterEntity);
        verify(shelterRepository, times(1)).findById(shelterId);
    }

    @Test
    @DisplayName("Should throw NotFoundException when shelter is not found by id")
    void should_throw_not_found_when_shelter_not_found_by_id() {
        final var shelterId = UUID.randomUUID();

        when(shelterRepository.findById(shelterId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> findShelter.findById(shelterId))
            .isInstanceOf(NotFoundException.class)
            .hasMessage("Shelter not found");

        verify(shelterRepository, times(1)).findById(shelterId);
    }

    @Test
    @DisplayName("Should throw NotFoundException without querying repository "
        + "when shelter id is null")
    void should_throw_not_found_when_shelter_id_is_null() {
        assertThatThrownBy(() -> findShelter.findById(null))
            .isInstanceOf(NotFoundException.class)
            .hasMessage("Shelter not found");

        verify(shelterRepository, never()).findById(any());
    }
}
