package com.bank.accounts;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.Architectures;

/** Reglas de arquitectura ejecutables: el diseño en capas se comprueba en cada build, no en una revisión manual. */
@AnalyzeClasses(packagesOf = AccountsApplication.class, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule layers = Architectures.layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Web").definedBy("com.bank.accounts.web..")
            .layer("Messaging").definedBy("com.bank.accounts.messaging..")
            .layer("Service").definedBy("com.bank.accounts.service..")
            .layer("Persistence").definedBy("com.bank.accounts.persistence..")
            .whereLayer("Web").mayNotBeAccessedByAnyLayer()
            .whereLayer("Messaging").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Web", "Messaging")
            .whereLayer("Persistence").mayOnlyBeAccessedByLayers("Service", "Web", "Messaging");

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories = noClasses().that().resideInAPackage("..web..")
            .should().dependOnClassesThat().haveSimpleNameEndingWith("Repository")
            .as("Los controladores no acceden a repositorios; pasan por el servicio");

    @ArchTest
    static final ArchRule noFieldInjection = noClasses().should().dependOnClassesThat()
            .haveFullyQualifiedName("org.springframework.beans.factory.annotation.Autowired")
            .as("Inyección por constructor, no por campo");

    @ArchTest
    static final ArchRule servicesAreNamed = classes().that().areAnnotatedWith(org.springframework.stereotype.Service.class)
            .should().haveSimpleNameEndingWith("Service");
}
