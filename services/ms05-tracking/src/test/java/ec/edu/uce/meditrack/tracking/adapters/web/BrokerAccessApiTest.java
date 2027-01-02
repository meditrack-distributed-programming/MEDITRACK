package ec.edu.uce.meditrack.tracking.adapters.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.meditrack.tracking.TestTokens;
import ec.edu.uce.meditrack.tracking.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The questions of RabbitMQ about the live alerts, asked as the broker asks them (form posts) with
 * tokens signed like the ones of Keycloak: who may connect, and which channel each one may read.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
@Tag("functional")
class BrokerAccessApiTest {

    private static final TestTokens TOKENS = new TestTokens();

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void useTheTestRealm(DynamicPropertyRegistry registry) {
        registry.add("meditrack.tokens.jwks-uri", TOKENS::jwksUri);
    }

    @AfterAll
    static void stopTheTestRealm() {
        TOKENS.stop();
    }

    @Test
    void aCoordinatorConnectsOnlyInTheNameOfTheirOwnFacility() throws Exception {
        String coordinator = TOKENS.staff("RECEIVING_COORDINATOR", "hosp-b");

        expect("user", "allow", "username", "hosp-b", "password", coordinator, "client_id", "hosp-b.screen1");
        // Their token, but the name of another hospital
        expect("user", "deny", "username", "hosp-c", "password", coordinator, "client_id", "hosp-c.screen1");
        // The client id of another hospital would take over the session of its coordinator
        expect("user", "deny", "username", "hosp-b", "password", coordinator, "client_id", "hosp-c.screen1");
        // Another role of the same hospital, and a password that is not a valid token
        expect("user", "deny", "username", "hosp-b", "password", TOKENS.staff("ORIGINATING_PHYSICIAN", "hosp-b"),
                "client_id", "hosp-b.screen1");
        expect("user", "deny", "username", "hosp-b", "password", "not-a-token", "client_id", "hosp-b.screen1");
    }

    @Test
    void aConnectedCoordinatorReadsOnlyTheChannelOfTheirFacility() throws Exception {
        expect("topic", "allow", "username", "hosp-b", "permission", "read",
                "routing_key", "meditrack.deadlines.escalations.hosp-b");
        expect("topic", "deny", "username", "hosp-b", "permission", "read",
                "routing_key", "meditrack.deadlines.escalations.hosp-c");
        // A wildcard would read every hospital; a coordinator never publishes
        expect("topic", "deny", "username", "hosp-b", "permission", "read",
                "routing_key", "meditrack.deadlines.escalations.*");
        expect("topic", "deny", "username", "hosp-b", "permission", "write",
                "routing_key", "meditrack.deadlines.escalations.hosp-b");
        // The session queues of their own client ids only
        expect("resource", "allow", "username", "hosp-b", "resource", "queue",
                "name", "mqtt-subscription-hosp-b.screen1qos1", "permission", "configure");
        expect("resource", "deny", "username", "hosp-b", "resource", "queue",
                "name", "mqtt-subscription-hosp-c.screen1qos1", "permission", "read");
    }

    /** Posts the fields as RabbitMQ does and checks the answer. */
    private void expect(String check, String answer, String... fields) throws Exception {
        var request = post("/internal/v1/mqtt/" + check).contentType(MediaType.APPLICATION_FORM_URLENCODED);
        for (int i = 0; i < fields.length; i += 2) {
            request.param(fields[i], fields[i + 1]);
        }
        mockMvc.perform(request).andExpect(status().isOk()).andExpect(content().string(answer));
    }
}
