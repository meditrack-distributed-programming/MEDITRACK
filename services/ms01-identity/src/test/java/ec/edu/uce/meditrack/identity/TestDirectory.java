package ec.edu.uce.meditrack.identity;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

/** A temporary Samba domain controller built from {@code deploy/samba-ad}. */
public final class TestDirectory {

    public static final String SECRETS = "/var/lib/samba/meditrack-secrets/";
    public static final String CA_CERTIFICATE = "/var/lib/samba/private/tls/ca.crt";

    private TestDirectory() {}

    /** The caller starts and closes the container, normally through the Testcontainers extension. */
    @SuppressWarnings("resource")
    public static GenericContainer<?> newContainer() {
        return new GenericContainer<>(
                        new ImageFromDockerfile("meditrack/samba-ad-test", false)
                                .withFileFromPath(".", Path.of("../../deploy/samba-ad")))
                // The certificate of the controller names this host, as in the Compose service
                .withCreateContainerCmdModifier(command -> command.withHostName("dc1"))
                .withExposedPorts(636)
                .waitingFor(Wait.forHealthcheck().withStartupTimeout(Duration.ofMinutes(5)));
    }

    /** Passwords generated for the synthetic users, by user name. */
    public static Map<String, String> passwords(GenericContainer<?> directory)
            throws IOException, InterruptedException {
        return read(directory, SECRETS + "synthetic-users.csv")
                .lines()
                .skip(1)
                .map(line -> line.split(","))
                .collect(Collectors.toMap(fields -> fields[0], fields -> fields[1]));
    }

    public static String read(GenericContainer<?> directory, String file)
            throws IOException, InterruptedException {
        return directory.execInContainer("cat", file).getStdout();
    }
}
