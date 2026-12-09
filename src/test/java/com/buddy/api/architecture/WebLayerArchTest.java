package com.buddy.api.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(
    packages = "com.buddy.api",
    importOptions = ImportOption.DoNotIncludeTests.class
)
class WebLayerArchTest {

    @ArchTest
    static final ArchRule WEB_MUST_NOT_ACCESS_DOMAIN_REPOSITORIES = noClasses()
        .that().resideInAPackage("..web..")
        .should().dependOnClassesThat().resideInAPackage("..domains..repositories..")
        .allowEmptyShould(true)
        .because("Controllers e componentes web nao podem acessar repositories diretamente; "
            + "delegue para interfaces de service em com.buddy.api.domains.<context>.services.");

    @ArchTest
    static final ArchRule WEB_MUST_NOT_ACCESS_DOMAIN_ENTITIES = noClasses()
        .that().resideInAPackage("..web..")
        .should().dependOnClassesThat().resideInAPackage("..domains..entities..")
        .allowEmptyShould(true)
        .because("A camada web nao pode acoplar-se a entidades JPA de dominio; "
            + "use DTOs record e mappers MapStruct.");

    @ArchTest
    static final ArchRule WEB_MUST_NOT_ACCESS_INTEGRATION_CLIENTS = noClasses()
        .that().resideInAPackage("..web..")
        .should().dependOnClassesThat().resideInAPackage("..integrations.clients..")
        .allowEmptyShould(true)
        .because("A camada web nao pode chamar clientes de integracao externa diretamente; "
            + "encapsule o acesso em services de dominio via ACL.");
}
