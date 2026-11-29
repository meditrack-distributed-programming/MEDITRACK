package ec.edu.uce.meditrack.notifications;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** A temporary DynamoDB Local for the tests that start the application. It needs Docker. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    // Same image as the Compose service
    @SuppressWarnings("resource")
    @Bean
    GenericContainer<?> dynamoDbLocal() {
        return new GenericContainer<>("amazon/dynamodb-local:3.3.0")
                .withCommand("-jar", "DynamoDBLocal.jar", "-inMemory", "-sharedDb")
                .withExposedPorts(8000)
                .waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofMinutes(3)));
    }

    @Bean
    DynamicPropertyRegistrar dynamoDbProperties(GenericContainer<?> dynamoDbLocal) {
        return registry -> {
            registry.add("meditrack.notices.endpoint", () -> "http://"
                    + dynamoDbLocal.getHost() + ":" + dynamoDbLocal.getMappedPort(8000));
            registry.add("meditrack.notices.create-table", () -> "true");
        };
    }
}
