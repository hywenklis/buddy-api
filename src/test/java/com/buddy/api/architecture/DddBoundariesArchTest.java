package com.buddy.api.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import java.util.Set;
import java.util.stream.Collectors;

@AnalyzeClasses(
    packages = "com.buddy.api",
    importOptions = ImportOption.DoNotIncludeTests.class
)
class DddBoundariesArchTest {

    private static final String DOMAINS_PREFIX = "com.buddy.api.domains.";

    @ArchTest
    void boundedContextsMustNotAccessOtherDomainRepositories(final JavaClasses importedClasses) {
        for (final String context : extractBoundedContexts(importedClasses)) {
            noClasses()
                .that().resideOutsideOfPackage("..domains." + context + "..")
                .should().dependOnClassesThat()
                .resideInAPackage("..domains." + context + ".repositories..")
                .allowEmptyShould(true)
                .because("Bounded contexts e camadas externas nao podem acessar repositories de '"
                    + context
                    + "' diretamente; exponha e consuma uma interface em "
                    + "com.buddy.api.domains."
                    + context
                    + ".services.")
                .check(importedClasses);
        }
    }

    @ArchTest
    void boundedContextsMustNotAccessOtherDomainServiceImplementations(
        final JavaClasses importedClasses
    ) {
        for (final String context : extractBoundedContexts(importedClasses)) {
            noClasses()
                .that().resideOutsideOfPackage("..domains." + context + "..")
                .should().dependOnClassesThat()
                .resideInAPackage("..domains." + context + "..services..impl..")
                .allowEmptyShould(true)
                .because("Bounded contexts e camadas externas nao podem depender diretamente de "
                    + "implementacoes de servico de '"
                    + context
                    + "'; dependa apenas da interface publica em com.buddy.api.domains."
                    + context
                    + ".services.")
                .check(importedClasses);
        }
    }

    private Set<String> extractBoundedContexts(final JavaClasses importedClasses) {
        return importedClasses.stream()
            .map(JavaClass::getPackageName)
            .filter(pkg -> pkg.startsWith(DOMAINS_PREFIX))
            .map(pkg -> pkg.substring(DOMAINS_PREFIX.length()).split("\\.")[0])
            .collect(Collectors.toSet());
    }
}
