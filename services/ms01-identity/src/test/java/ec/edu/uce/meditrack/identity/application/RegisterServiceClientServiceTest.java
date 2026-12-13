package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import java.util.ArrayList;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Registration of the automation client. */
class RegisterServiceClientServiceTest {

    private static final String SECRET = "s".repeat(40);
    private static final Set<String> SCOPES = Set.of("notifications:create");

    private final InMemoryClients clients = new InMemoryClients();
    private final RegisterServiceClientService service =
            new RegisterServiceClientService(clients, new FakeHasher(new ArrayList<>()));

    @Test
    void storesTheHashAndNotTheSecret() {
        assertThat(service.register("n8n", SECRET, SCOPES)).isTrue();

        ServiceClient stored = clients.findByClientId("n8n").orElseThrow();
        assertThat(stored.secretHash()).isEqualTo("hashed:" + SECRET);
        assertThat(stored.active()).isTrue();
    }

    @Test
    void refusesAWeakOrTooLongSecretWithoutRepeatingIt() {
        for (String secret : new String[] {"short-secret", "x".repeat(73), null}) {
            assertThatThrownBy(() -> service.register("n8n", secret, SCOPES))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining("short-secret")
                    .hasMessageNotContaining("xxxx");
        }
        assertThat(clients.writes).isZero();
    }
}
