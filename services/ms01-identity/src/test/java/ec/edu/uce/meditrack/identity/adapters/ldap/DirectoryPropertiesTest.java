package ec.edu.uce.meditrack.identity.adapters.ldap;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** The connection to the directory never sends a password without TLS. */
class DirectoryPropertiesTest {

    @Test
    void refusesAConnectionWithoutTls() {
        assertThatThrownBy(() -> new DirectoryProperties(
                        URI.create("ldap://localhost:389"),
                        "meditrack.local",
                        "OU=MediTrack,DC=meditrack,DC=local",
                        "",
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(3)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ldaps");
    }
}
