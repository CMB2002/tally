package com.tally.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Dependency rules enforced at build time, so the layering cannot erode silently. */
@AnalyzeClasses(packages = "com.tally", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule layers = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Web").definedBy("com.tally.web..")
            .layer("Application").definedBy("com.tally.application..")
            .layer("Domain").definedBy("com.tally.domain..")
            .layer("Persistence").definedBy("com.tally.infrastructure.persistence..")
            .layer("Security").definedBy("com.tally.infrastructure.security..")
            .layer("Outbox").definedBy("com.tally.infrastructure.outbox..")
            .whereLayer("Web").mayNotBeAccessedByAnyLayer()
            .whereLayer("Application").mayOnlyBeAccessedByLayers("Web", "Outbox")
            .whereLayer("Persistence").mayOnlyBeAccessedByLayers("Application", "Security")
            .whereLayer("Outbox").mayNotBeAccessedByAnyLayer();

    @ArchTest
    static final ArchRule domainIsFrameworkFree = noClasses()
            .that().resideInAPackage("com.tally.domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "com.tally.web..", "com.tally.application..", "com.tally.infrastructure..")
            .because("the domain model must stay independent of frameworks and outer layers (JPA mapping annotations excepted)");

    @ArchTest
    static final ArchRule controllersDoNotTouchRepositories = noClasses()
            .that().resideInAPackage("com.tally.web..")
            .should().dependOnClassesThat().resideInAPackage("com.tally.infrastructure.persistence..");

    @ArchTest
    static final ArchRule servicesAreNamedAndPlaced = classes()
            .that().areAnnotatedWith(org.springframework.stereotype.Service.class)
            .should().haveSimpleNameEndingWith("Service");
}
