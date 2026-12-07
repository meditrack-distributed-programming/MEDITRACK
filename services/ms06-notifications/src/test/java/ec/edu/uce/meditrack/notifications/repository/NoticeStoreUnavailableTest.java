package ec.edu.uce.meditrack.notifications.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/** A database that does not answer is reported as such, within the time limits. */
class NoticeStoreUnavailableTest {

    // Nothing listens on port 1
    private static final URI NOWHERE = URI.create("http://localhost:1");

    private static final DynamoDbClient CLIENT = DynamoDbClient.builder()
            .region(Region.US_EAST_1)
            .endpointOverride(NOWHERE)
            .credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create("local", "local")))
            .httpClient(UrlConnectionHttpClient.create())
            .overrideConfiguration(override -> override
                    .apiCallTimeout(Duration.ofSeconds(2)))
            .build();

    private final NoticeRepository repository = new DynamoDbNoticeRepository(CLIENT,
            new NoticeTableProperties("notices", "us-east-1", NOWHERE, false,
                    Duration.ofSeconds(1), Duration.ofSeconds(2)));

    @AfterAll
    static void closeTheClient() {
        CLIENT.close();
    }

    @Test
    void listingFailsAsUnavailable() {
        assertThatThrownBy(() -> repository.findByRecipient("ana", 20, null))
                .isInstanceOf(NoticeStoreUnavailableException.class);
    }

    @Test
    void markingAsReadFailsAsUnavailable() {
        assertThatThrownBy(() -> repository.markAsRead("ana", "id", Instant.now()))
                .isInstanceOf(NoticeStoreUnavailableException.class);
    }
}
