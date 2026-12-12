package ec.edu.uce.meditrack.facilities.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.facilities.TestTokens;
import ec.edu.uce.meditrack.facilities.TestcontainersConfiguration;
import ec.edu.uce.meditrack.facilities.model.CareLevel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.yaml.snakeyaml.Yaml;

/**
 * The contract (openapi.yaml, written first) and the running API must say the same. The test fails
 * when someone adds, removes or renames an operation, a parameter, a status code or a field in one
 * place and not in the other.
 */
@SpringBootTest(properties =
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed")
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class OpenApiContractTest {

    private static final List<String> METHODS = List.of("get", "post", "put", "patch", "delete");
    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheKeyServer(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheKeyServer() {
        TOKENS.stop();
    }

    @Test
    void theApiHasTheOperationsOfTheContractAndNoOthers() throws Exception {
        assertThat(operations(running())).containsOnlyKeys(operations(contract()).keySet());
    }

    @Test
    void everyOperationAnswersTheStatusCodesOfTheContract() throws Exception {
        Map<String, Map<String, Object>> expected = operations(contract());
        Map<String, Map<String, Object>> actual = operations(running());
        for (String operation : expected.keySet()) {
            assertThat(statusCodes(actual.get(operation)))
                    .as("status codes of %s", operation)
                    .isEqualTo(statusCodes(expected.get(operation)));
        }
    }

    @Test
    void everyOperationTakesTheQueryParametersOfTheContract() throws Exception {
        Map<String, Map<String, Object>> expected = operations(contract());
        Map<String, Map<String, Object>> actual = operations(running());
        for (String operation : expected.keySet()) {
            assertThat(queryParameters(actual.get(operation)))
                    .as("query parameters of %s", operation)
                    .isEqualTo(queryParameters(expected.get(operation)));
        }
    }

    @Test
    void theFacilityHasTheFieldsOfTheContract() throws Exception {
        assertThat(properties(running(), "FacilityResponse"))
                .isEqualTo(properties(contract(), "Facility"));
        assertThat(properties(running(), "FacilityListResponse"))
                .isEqualTo(properties(contract(), "FacilityList"));
    }

    @Test
    void theRequestBodiesHaveTheFieldsOfTheContract() throws Exception {
        for (String schema : List.of("CreateFacilityRequest", "UpdateFacilityRequest")) {
            assertThat(properties(running(), schema))
                    .as("fields of %s", schema)
                    .isEqualTo(properties(contract(), schema));
        }
    }

    @Test
    void theFieldsThatMustBeSentAreTheOnesOfTheContract() throws Exception {
        assertThat(required(running(), "CreateFacilityRequest"))
                .isEqualTo(required(contract(), "CreateFacilityRequest"));
    }

    @Test
    void theCareLevelsAreTheOnesOfTheContract() throws Exception {
        List<String> expected = strings(schema(contract(), "CareLevel").get("enum"));

        assertThat(Arrays.stream(CareLevel.values()).map(Enum::name).toList())
                .containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void aRealAnswerHasExactlyTheFieldsOfTheContract() throws Exception {
        String body = mockMvc.perform(get("/api/v1/facilities/hospital-b")
                        .header("Authorization", "Bearer " + TOKENS.person("PATIENT")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> facility = map(new Yaml().load(body));

        assertThat(facility.keySet()).isEqualTo(properties(contract(), "Facility"));
        assertThat(facility.get("careLevel")).isIn(strings(schema(contract(), "CareLevel").get("enum")));
        assertThat(facility.get("traumatologyEnabled")).isInstanceOf(Boolean.class);
        assertThat(facility.get("active")).isInstanceOf(Boolean.class);
    }

    // --- reading both descriptions

    private static Map<String, Object> contract() throws Exception {
        // The tests run in the folder of the service, where openapi.yaml lives
        return map(new Yaml().load(Files.readString(Path.of("openapi.yaml"))));
    }

    private Map<String, Object> running() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        // JSON is a subset of YAML
        return map(new Yaml().load(json));
    }

    /** Operations by name, for example "get /api/v1/facilities". */
    private static Map<String, Map<String, Object>> operations(Map<String, Object> description) {
        Map<String, Map<String, Object>> operations = new HashMap<>();
        map(description.get("paths")).forEach((path, item) -> {
            for (String method : METHODS) {
                Object operation = map(item).get(method);
                if (operation != null) {
                    operations.put(method + " " + path, map(operation));
                }
            }
        });
        return operations;
    }

    private static Set<String> statusCodes(Map<String, Object> operation) {
        Set<String> codes = new TreeSet<>();
        map(operation.get("responses")).keySet().forEach(code -> codes.add(String.valueOf(code)));
        return codes;
    }

    private static Set<String> queryParameters(Map<String, Object> operation) {
        Set<String> names = new TreeSet<>();
        Object parameters = operation.get("parameters");
        if (parameters instanceof List<?> list) {
            for (Object parameter : list) {
                Map<String, Object> p = map(parameter);
                if ("query".equals(p.get("in"))) {
                    names.add((String) p.get("name"));
                }
            }
        }
        return names;
    }

    private static Map<String, Object> schema(Map<String, Object> description, String name) {
        return map(map(map(description.get("components")).get("schemas")).get(name));
    }

    private static Set<String> properties(Map<String, Object> description, String name) {
        return new TreeSet<>(map(schema(description, name).get("properties")).keySet());
    }

    private static Set<String> required(Map<String, Object> description, String name) {
        return new TreeSet<>(strings(schema(description, name).get("required")));
    }

    private static List<String> strings(Object values) {
        List<String> result = new ArrayList<>();
        if (values instanceof List<?> list) {
            list.forEach(value -> result.add(String.valueOf(value)));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
