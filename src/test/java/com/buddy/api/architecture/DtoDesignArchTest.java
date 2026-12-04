package com.buddy.api.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.buddy.api.domains.authentication.dtos.AuthenticatedUser;
import com.buddy.api.web.accounts.requests.PasswordPolicy;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;

@AnalyzeClasses(
    packages = "com.buddy.api",
    importOptions = ImportOption.DoNotIncludeTests.class
)
class DtoDesignArchTest {

    private static final Set<String> ALLOWED_NON_RECORD_TYPES = Set.of(
        AuthenticatedUser.class.getName(),
        PasswordPolicy.class.getName()
    );

    @ArchTest
    static final ArchRule DATA_CONTRACTS_MUST_BE_RECORDS = classes()
        .that().resideInAnyPackage("..domains..dtos..", "..web..requests..", "..web..responses..")
        .and(new DescribedPredicate<>("top-level types outside documented exceptions") {
            @Override
            public boolean test(final JavaClass javaClass) {
                return !javaClass.isNestedClass()
                    && !ALLOWED_NON_RECORD_TYPES.contains(javaClass.getName());
            }
        })
        .should(new ArchCondition<>("be Java records") {
            @Override
            public void check(final JavaClass javaClass, final ConditionEvents events) {
                if (!javaClass.isRecord()) {
                    events.add(SimpleConditionEvent.violated(
                        javaClass,
                        javaClass.getName() + " nao eh Java record"));
                }
            }
        })
        .allowEmptyShould(true)
        .because("Contratos de transporte em dtos/requests/responses devem ser Java records "
            + "imutaveis. Excecoes justificadas (AuthenticatedUser, PasswordPolicy) ficam "
            + "explicitamente isoladas.");
}
