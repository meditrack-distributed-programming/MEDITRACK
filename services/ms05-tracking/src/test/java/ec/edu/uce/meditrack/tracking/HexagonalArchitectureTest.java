package ec.edu.uce.meditrack.tracking;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Keeps the dependencies pointing inwards, as in MS-03: adapters depend on the core, never the other
 * way round, and the core knows no framework, no Kafka and no SQL.
 */
@AnalyzeClasses(
        packages = "ec.edu.uce.meditrack.tracking",
        importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    private static final String DOMAIN = "..tracking.domain..";
    private static final String APPLICATION = "..tracking.application..";
    private static final String PORTS = "..tracking.ports..";
    private static final String ADAPTERS = "..tracking.adapters..";

    @ArchTest
    static final ArchRule domainDependsOnNoOtherLayer = noClasses()
            .that().resideInAPackage(DOMAIN)
            .should().dependOnClassesThat().resideInAnyPackage(APPLICATION, PORTS, ADAPTERS);

    @ArchTest
    static final ArchRule coreDoesNotDependOnAdapters = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION, PORTS)
            .should().dependOnClassesThat().resideInAPackage(ADAPTERS);

    @ArchTest
    static final ArchRule coreIsFrameworkFree = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION, PORTS)
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "jakarta..", "org.apache.kafka..", "java.sql..");

    @ArchTest
    static final ArchRule portsDoNotDependOnUseCases = noClasses()
            .that().resideInAPackage(PORTS)
            .should().dependOnClassesThat().resideInAPackage(APPLICATION);

    @ArchTest
    static final ArchRule adaptersAreIndependentFromEachOther = slices()
            .matching("..tracking.adapters.(*)..")
            .should().notDependOnEachOther();
}
