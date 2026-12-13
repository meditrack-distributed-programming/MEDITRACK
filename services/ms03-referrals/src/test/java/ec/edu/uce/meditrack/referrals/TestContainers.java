package ec.edu.uce.meditrack.referrals;

import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;

/**
 * One OpenSearch and one Kafka for all the tests of the run. Each starts the first time a test asks
 * for it and stays until the end, so the slow start is paid once. Every test uses its own alias or
 * topic, so the tests do not see each other's data. They need Docker.
 */
public final class TestContainers {

    private static GenericContainer<?> openSearch;
    private static KafkaContainer kafka;

    private TestContainers() {}

    /** The address of OpenSearch, for example {@code http://localhost:49153}. */
    public static synchronized String openSearchUrl() {
        if (openSearch == null) {
            openSearch = new GenericContainer<>("opensearchproject/opensearch:2.17.1")
                    .withEnv("discovery.type", "single-node")
                    .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                    .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                    .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m")
                    .withExposedPorts(9200)
                    .waitingFor(Wait.forHttp("/_cluster/health").forStatusCode(200)
                            .withStartupTimeout(Duration.ofMinutes(3)));
            openSearch.start();
        }
        return "http://" + openSearch.getHost() + ":" + openSearch.getMappedPort(9200);
    }

    /** The bootstrap servers of Kafka. The 3.9 image does not start with this Testcontainers. */
    public static synchronized String kafkaServers() {
        if (kafka == null) {
            kafka = new KafkaContainer("apache/kafka:3.8.0");
            kafka.start();
        }
        return kafka.getBootstrapServers();
    }
}
