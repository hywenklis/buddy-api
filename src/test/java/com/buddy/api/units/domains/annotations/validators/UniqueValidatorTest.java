package com.buddy.api.units.domains.annotations.validators;

import static com.buddy.api.commons.enums.UniqueType.CPF;
import static com.buddy.api.commons.enums.UniqueType.EMAIL;
import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.buddy.api.commons.configurations.annotations.Unique;
import com.buddy.api.commons.configurations.annotations.validators.UniqueValidator;
import com.buddy.api.commons.enums.UniqueType;
import com.buddy.api.domains.shelter.dtos.ShelterDto;
import com.buddy.api.domains.shelter.services.FindShelter;
import com.buddy.api.units.UnitTestAbstract;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;


class UniqueValidatorTest extends UnitTestAbstract {

    @Mock
    private FindShelter findShelter;

    @Mock
    private ConstraintValidatorContext context;

    @Mock
    private Unique uniqueAnnotation;

    @InjectMocks
    private UniqueValidator uniqueValidator;

    @DisplayName("isValid should return true when value is null or empty")
    @ParameterizedTest
    @MethodSource("provideNullOrEmptyValues")
    void isValid_ShouldReturnTrue_WhenValueIsNullOrEmpty(final String value) {
        boolean result = uniqueValidator.isValid(value, context);

        assertThat(result).isTrue();

        verifyNoInteractions(findShelter, findShelter);
    }

    @DisplayName("isValid should return true when value is unique in the repository")
    @ParameterizedTest
    @MethodSource("provideUniqueValues")
    void isValid_ShouldReturnTrue_WhenValueIsUnique(final UniqueType type,
                                                    final String uniqueValue) {
        when(uniqueAnnotation.value()).thenReturn(type);

        uniqueValidator.initialize(uniqueAnnotation);
        boolean result = uniqueValidator.isValid(uniqueValue, context);

        assertThat(result).isTrue();

        verifyRepositoryMethodInvocation(type, uniqueValue, 1);
    }

    @DisplayName("isValid should return false when value is not unique in the repository")
    @ParameterizedTest
    @MethodSource("provideNonUniqueValues")
    void isValid_ShouldReturnFalse_WhenValueIsNotUnique(final UniqueType type,
                                                        final String nonUniqueValue) {
        var cpf = ShelterDto.builder().cpfResponsible(nonUniqueValue).build();
        var email = ShelterDto.builder().email(nonUniqueValue).build();

        when(uniqueAnnotation.value()).thenReturn(type);

        mockRepositoryByType(type, nonUniqueValue, cpf, email);

        uniqueValidator.initialize(uniqueAnnotation);
        boolean result = uniqueValidator.isValid(nonUniqueValue, context);

        assertThat(result).isFalse();

        verifyRepositoryMethodInvocation(type, nonUniqueValue, 1);
    }


    private static Stream<Arguments> provideNullOrEmptyValues() {
        return Stream.of(
            Arguments.of((String) null),
            Arguments.of("")
        );
    }

    private static Stream<Arguments> provideNonUniqueValues() {
        return Stream.of(
            Arguments.of(CPF, "nonUniqueCpf"),
            Arguments.of(EMAIL, "nonUniqueEmail")
        );
    }

    private static Stream<Arguments> provideUniqueValues() {
        return Stream.of(
            Arguments.of(CPF, "uniqueCpf"),
            Arguments.of(EMAIL, "uniqueEmail")
        );
    }

    private void mockRepositoryByType(final UniqueType type,
                                      final String nonUniqueValue,
                                      final ShelterDto shelterDtoByCpf,
                                      final ShelterDto shelterDtoByEmail) {
        if (type == CPF) {
            when(findShelter.findShelterByCpfResponsible(nonUniqueValue)).thenReturn(
                Optional.of(shelterDtoByCpf));
        } else if (type == EMAIL) {
            when(findShelter.findShelterByEmail(nonUniqueValue)).thenReturn(
                Optional.of(shelterDtoByEmail));
        }
    }

    private void verifyRepositoryMethodInvocation(final UniqueType type,
                                                  final String value,
                                                  final int times) {
        switch (type) {
            case CPF:
                verify(findShelter, times(times)).findShelterByCpfResponsible(value);
                break;
            case EMAIL:
                verify(findShelter, times(times)).findShelterByEmail(value);
                break;
            default:
                throw new IllegalArgumentException("Unsupported validation type: " + type);
        }
    }
}
