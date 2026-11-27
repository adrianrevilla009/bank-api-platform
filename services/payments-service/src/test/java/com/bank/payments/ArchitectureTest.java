package com.bank.payments;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.Architectures;

@AnalyzeClasses(packagesOf = PaymentsApplication.class, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule layers = Architectures.layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Web").definedBy("com.bank.payments.web..")
            .layer("Service").definedBy("com.bank.payments.service..")
            .layer("Client").definedBy("com.bank.payments.client..")
            .layer("Persistence").definedBy("com.bank.payments.persistence..")
            .layer("Outbox").definedBy("com.bank.payments.outbox..")
            .whereLayer("Web").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Web")
            .whereLayer("Client").mayOnlyBeAccessedByLayers("Service")
            .whereLayer("Outbox").mayOnlyBeAccessedByLayers("Service");

    @ArchTest
    static final ArchRule clientsDoNotDependOnPersistence = noClasses().that().resideInAPackage("..client..")
            .should().dependOnClassesThat().resideInAPackage("..persistence..");

    /** Una llamada remota con una transacción abierta bloquea conexiones de base de datos: se prohíbe por diseño. */
    @ArchTest
    static final ArchRule paymentServiceIsNotTransactionalAsAWhole = noClasses()
            .that().haveSimpleName("PaymentService")
            .should().beAnnotatedWith(org.springframework.transaction.annotation.Transactional.class);
}
