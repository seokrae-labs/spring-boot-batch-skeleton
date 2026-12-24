package com.example.batch;

import static com.tngtech.archunit.base.DescribedPredicate.alwaysTrue;
import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packagesOf = BatchApplication.class, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = BatchApplication.class.getPackageName();
    private static final String DOMAIN = ROOT + ".*.domain..";
    private static final String JOB = ROOT + ".*.job..";
    private static final String INFRASTRUCTURE = ROOT + ".*.infrastructure..";
    private static final String SHARED = ROOT + ".shared..";

    @ArchTest
    static final ArchRule domainClassesResideInKnownLayers = classes()
            .that().resideInAPackage(ROOT + ".*..")
            .and().resideOutsideOfPackage(SHARED)
            .should().resideInAnyPackage(DOMAIN, JOB, INFRASTRUCTURE)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainDependsOnlyOnJavaAndDomain = classes()
            .that().resideInAPackage(DOMAIN)
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", DOMAIN)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule jobDoesNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage(JOB)
            .should().dependOnClassesThat().resideInAPackage(INFRASTRUCTURE)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule infrastructureDoesNotDependOnJob = noClasses()
            .that().resideInAPackage(INFRASTRUCTURE)
            .should().dependOnClassesThat().resideInAPackage(JOB)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainsDoNotDependOnEachOther = slices()
            .matching(ROOT + ".(*)..")
            .should().notDependOnEachOther()
            .ignoreDependency(resideInAPackage(SHARED), alwaysTrue())
            .ignoreDependency(alwaysTrue(), resideInAPackage(SHARED))
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule applicationAndSharedDoNotDependOnDomains = noClasses()
            .that().resideInAnyPackage(ROOT, SHARED)
            .should().dependOnClassesThat(resideInAPackage(ROOT + ".*..").and(not(resideInAPackage(SHARED))));
}
