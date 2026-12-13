package ec.edu.uce.meditrack.referrals;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Keeps the dependencies pointing inwards: adapters depend on the core, never the other way round.
 *
 * <p>Empty matches are allowed because some packages are filled by later tasks.
 */
@AnalyzeClasses(
        packages = "ec.edu.uce.meditrack.referrals",
        importOptions = ImportOption.DoNotIncludeTests.class)
class HexagonalArchitectureTest {

    private static final String DOMAIN = "..referrals.domain..";
    private static final String APPLICATION = "..referrals.application..";
    private static final String PORTS = "..referrals.ports..";
    private static final String QUERY = "..referrals.query..";
    private static final String ADAPTERS = "..referrals.adapters..";

    @ArchTest
    static final ArchRule domainDependsOnNoOtherLayer = noClasses()
            .that().resideInAPackage(DOMAIN)
            .should().dependOnClassesThat().resideInAnyPackage(APPLICATION, PORTS, QUERY, ADAPTERS)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule coreDoesNotDependOnAdapters = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION, PORTS, QUERY)
            .should().dependOnClassesThat().resideInAPackage(ADAPTERS)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule coreIsFrameworkFree = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION, PORTS, QUERY)
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework..", "jakarta..")
            .allowEmptyShould(true);

    /**
     * The circuit breakers are decorators of the ports, built in the adapters: the core never knows
     * that they exist (open/closed principle, low coupling).
     */
    @ArchTest
    static final ArchRule coreDoesNotKnowTheResilienceLibrary = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION, PORTS, QUERY)
            .should().dependOnClassesThat()
            .resideInAnyPackage("io.github.resilience4j..", "..referrals.resilience..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule portsDoNotDependOnUseCases = noClasses()
            .that().resideInAPackage(PORTS)
            .should().dependOnClassesThat().resideInAPackage(APPLICATION)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule adaptersAreIndependentFromEachOther = slices()
            .matching("..referrals.adapters.(*)..")
            .should().notDependOnEachOther()
            .allowEmptyShould(true);
}
