package ec.edu.uce.meditrack.identity.adapters.ldap;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.resilience.CircuitBreakerProperties;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Behaviour that can be checked without a directory. */
class LdapDirectoryAdapterTest {

    private static final Credentials CREDENTIALS = new Credentials("physician01", "any password");

    @Test
    void refusesAConnectionWithoutTls() {
        assertThatThrownBy(() -> properties("ldap://localhost:389"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ldaps");
    }

    @Test
    void reportsAnUnreachableDirectoryAsUnavailable() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        DirectoryPort directory = adapter("ldaps://localhost:" + closedPort);

        assertThatThrownBy(() -> directory.authenticate(CREDENTIALS))
                .isInstanceOf(DirectoryUnavailableException.class);
    }

    private static DirectoryProperties properties(String url) {
        return new DirectoryProperties(
                URI.create(url),
                "meditrack.local",
                "OU=MediTrack,DC=meditrack,DC=local",
                "",
                Duration.ofSeconds(2),
                Duration.ofSeconds(3));
    }

    private static DirectoryPort adapter(String url) {
        LdapDirectoryConfiguration configuration = new LdapDirectoryConfiguration();
        DirectoryProperties properties = properties(url);
        var contextSource = configuration.directoryContextSource(properties);
        contextSource.afterPropertiesSet();
        return configuration.directoryPort(contextSource, properties,
                CircuitBreakerRegistry.ofDefaults(), new CircuitBreakerProperties(
                        10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2)));
    }
}
