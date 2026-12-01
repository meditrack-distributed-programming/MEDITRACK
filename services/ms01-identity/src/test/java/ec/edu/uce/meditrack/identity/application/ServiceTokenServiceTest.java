package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.ClientCredentials;
import ec.edu.uce.meditrack.identity.domain.InvalidClientException;
import ec.edu.uce.meditrack.identity.domain.InvalidScopeException;
import ec.edu.uce.meditrack.identity.domain.ServiceClient;
import ec.edu.uce.meditrack.identity.domain.ServiceToken;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Rules of the client credentials grant, without database or real hashing. */
class ServiceTokenServiceTest {

    private static final String SECRET = "synthetic-secret-of-the-automation";
    private static final Set<String> SCOPES = Set.of("notifications:create", "notifications:read");

    private final InMemoryClients clients = new InMemoryClients();
    private final List<String> comparisons = new ArrayList<>();
    private final FakeHasher hasher = new FakeHasher(comparisons);
    private final ServiceTokenService service = new ServiceTokenService(clients, hasher,
            (clientId, scopes) -> new AccessToken("token-of-" + clientId, Duration.ofMinutes(5)));

    @Test
    void givesEveryScopeOfTheClientWhenNoneIsRequested() {
        register(true);

        ServiceToken token = service.issue(new ClientCredentials("n8n", SECRET), Set.of());

        assertThat(token.token().value()).isEqualTo("token-of-n8n");
        assertThat(token.scopes()).isEqualTo(SCOPES);
    }

    @Test
    void limitsTheTokenToTheRequestedScope() {
        register(true);

        ServiceToken token = service.issue(
                new ClientCredentials("n8n", SECRET), Set.of("notifications:create"));

        assertThat(token.scopes()).containsExactly("notifications:create");
    }

    @Test
    void refusesAScopeThatTheClientDoesNotHave() {
        register(true);

        assertThatThrownBy(() -> service.issue(
                        new ClientCredentials("n8n", SECRET), Set.of("accounts:delete")))
                .isInstanceOf(InvalidScopeException.class);
    }

    @Test
    void refusesAWrongSecret() {
        register(true);

        assertThatThrownBy(() -> service.issue(
                        new ClientCredentials("n8n", "another-secret"), Set.of()))
                .isInstanceOf(InvalidClientException.class);
    }

    @Test
    void refusesAnUnknownClientAfterTheSameComparison() {
        assertThatThrownBy(() -> service.issue(
                        new ClientCredentials("nobody", SECRET), Set.of()))
                .isInstanceOf(InvalidClientException.class);
        assertThat(comparisons).hasSize(1);
    }

    @Test
    void refusesADisabledClient() {
        register(false);

        assertThatThrownBy(() -> service.issue(new ClientCredentials("n8n", SECRET), Set.of()))
                .isInstanceOf(InvalidClientException.class);
    }

    @Test
    void refusesASecretTooLongForTheHashWithoutHashingIt() {
        register(true);

        assertThatThrownBy(() -> service.issue(
                        new ClientCredentials("n8n", "x".repeat(73)), Set.of()))
                .isInstanceOf(InvalidClientException.class);
        assertThat(comparisons).isEmpty();
    }

    @Test
    void keepsSecretsOutOfTheTextForms() {
        assertThat(new ClientCredentials("n8n", SECRET).toString()).doesNotContain(SECRET);
        assertThat(new ServiceClient("n8n", "hash-value", SCOPES, true).toString())
                .doesNotContain("hash-value");
    }

    private void register(boolean active) {
        clients.save(new ServiceClient("n8n", hasher.hash(SECRET), SCOPES, active));
    }
}
