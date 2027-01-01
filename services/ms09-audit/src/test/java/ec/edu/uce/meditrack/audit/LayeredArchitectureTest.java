package ec.edu.uce.meditrack.audit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Keeps the dependencies going downwards: the two entries (the controller for HTTP and the consumer
 * for the events), then service, then repository. Only the consumer knows Kafka.
 */
@AnalyzeClasses(
        packages = "ec.edu.uce.meditrack.audit",
        importOptions = ImportOption.DoNotIncludeTests.class)
class LayeredArchitectureTest {

    private static final String CONTROLLER = "..audit.controller..";
    private static final String CONSUMER = "..audit.consumer..";
    private static final String SERVICE = "..audit.service..";
    private static final String REPOSITORY = "..audit.repository..";
    private static final String MODEL = "..audit.model..";
    private static final String CONFIG = "..audit.config..";

    @ArchTest
    static final ArchRule layersDependDownwards = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Controller").definedBy(CONTROLLER)
            .layer("Consumer").definedBy(CONSUMER)
            .layer("Service").definedBy(SERVICE)
            .layer("Repository").definedBy(REPOSITORY)
            .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
            .whereLayer("Consumer").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller", "Consumer")
            .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service");

    @ArchTest
    static final ArchRule modelDependsOnNoLayerNorFramework = noClasses()
            .that().resideInAPackage(MODEL)
            .should().dependOnClassesThat()
            .resideInAnyPackage(CONTROLLER, CONSUMER, SERVICE, REPOSITORY,
                    "org.springframework..", "jakarta..", "org.apache.kafka..");

    @ArchTest
    static final ArchRule lowerLayersDoNotKnowAboutKafkaNorHttp = noClasses()
            .that().resideInAnyPackage(SERVICE, REPOSITORY)
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.apache.kafka..", "org.springframework.web..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule layersDoNotDependOnTheConfiguration = noClasses()
            .that().resideInAnyPackage(CONTROLLER, CONSUMER, SERVICE, REPOSITORY, MODEL)
            .should().dependOnClassesThat().resideInAPackage(CONFIG);
}
