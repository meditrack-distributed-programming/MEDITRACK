package ec.edu.uce.meditrack.patients;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** Keeps the dependencies going downwards: controller, then service, then repository. */
@AnalyzeClasses(
        packages = "ec.edu.uce.meditrack.patients",
        importOptions = ImportOption.DoNotIncludeTests.class)
class LayeredArchitectureTest {

    private static final String CONTROLLER = "..patients.controller..";
    private static final String SERVICE = "..patients.service..";
    private static final String REPOSITORY = "..patients.repository..";
    private static final String MODEL = "..patients.model..";
    private static final String CONFIG = "..patients.config..";

    @ArchTest
    static final ArchRule layersDependDownwards = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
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
                    "org.springframework..", "jakarta..");

    @ArchTest
    static final ArchRule lowerLayersDoNotKnowAboutHttp = noClasses()
            .that().resideInAnyPackage(SERVICE, REPOSITORY)
            .should().dependOnClassesThat()
            .resideInAnyPackage("org.springframework.web..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule layersDoNotDependOnTheConfiguration = noClasses()
            .that().resideInAnyPackage(CONTROLLER, SERVICE, REPOSITORY, MODEL)
            .should().dependOnClassesThat().resideInAPackage(CONFIG);
}
