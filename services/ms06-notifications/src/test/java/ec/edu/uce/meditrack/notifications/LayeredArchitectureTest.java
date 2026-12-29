package ec.edu.uce.meditrack.notifications;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Keeps the dependencies going downwards: controller, then service, then repository.
 *
 * <p>Empty layers and matches are allowed because some packages are filled by later tasks.
 */
@AnalyzeClasses(
        packages = "ec.edu.uce.meditrack.notifications",
        importOptions = ImportOption.DoNotIncludeTests.class)
class LayeredArchitectureTest {

    private static final String CONTROLLER = "..notifications.controller..";
    private static final String SERVICE = "..notifications.service..";
    private static final String REPOSITORY = "..notifications.repository..";
    private static final String MODEL = "..notifications.model..";
    private static final String CONFIG = "..notifications.config..";

    @ArchTest
    static final ArchRule layersDependDownwards = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .withOptionalLayers(true)
            .layer("Controller").definedBy(CONTROLLER)
            .layer("Service").definedBy(SERVICE)
            .layer("Repository").definedBy(REPOSITORY)
            .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller")
            .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service");

    @ArchTest
    static final ArchRule modelDependsOnNoLayerNorFramework = noClasses()
            .that().resideInAPackage(MODEL)
            .should().dependOnClassesThat()
            .resideInAnyPackage(CONTROLLER, SERVICE, REPOSITORY,
                    "org.springframework..", "jakarta..", "software.amazon..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule onlyDataAccessUsesTheAwsSdk = noClasses()
            .that().resideInAnyPackage(CONTROLLER, SERVICE)
            .should().dependOnClassesThat().resideInAPackage("software.amazon..")
            .allowEmptyShould(true);

    /**
     * The circuit breakers are decorators built in the repository (DynamoDB) and in the
     * configuration (download of the Keycloak keys): the controllers, the rules and the model never
     * know that they exist (open/closed principle, low coupling).
     */
    @ArchTest
    static final ArchRule onlyDataAccessAndConfigurationUseTheResilienceLibrary = noClasses()
            .that().resideInAnyPackage(CONTROLLER, SERVICE, MODEL)
            .should().dependOnClassesThat().resideInAPackage("io.github.resilience4j..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule lowerLayersDoNotKnowAboutHttp = noClasses()
            .that().resideInAnyPackage(SERVICE, REPOSITORY)
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web..", "jakarta.servlet..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule layersDoNotDependOnTheConfiguration = noClasses()
            .that().resideInAnyPackage(CONTROLLER, SERVICE, REPOSITORY, MODEL)
            .should().dependOnClassesThat().resideInAPackage(CONFIG)
            .allowEmptyShould(true);
}
