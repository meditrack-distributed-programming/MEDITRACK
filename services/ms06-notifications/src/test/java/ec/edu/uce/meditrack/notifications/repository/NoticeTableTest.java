package ec.edu.uce.meditrack.notifications.repository;

import static org.assertj.core.api.Assertions.assertThat;

import ec.edu.uce.meditrack.notifications.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.TableDescription;

/** Checks the table created in DynamoDB Local. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class NoticeTableTest {

    @Autowired
    private DynamoDbClient dynamoDb;

    @Autowired
    private NoticeTableProperties properties;

    @Test
    void createsTheTableWithRecipientAndItemKeys() {
        TableDescription table = describe();

        assertThat(table.keySchema())
                .extracting(key -> key.attributeName() + ":" + key.keyType())
                .containsExactly("recipient_id:" + KeyType.HASH, "item_key:" + KeyType.RANGE);
        assertThat(table.billingModeSummary().billingMode())
                .isEqualTo(BillingMode.PAY_PER_REQUEST);
    }

    @Test
    void canBeCreatedAgainWithoutFailing() {
        NoticeTable.createIfMissing(dynamoDb, properties.tableName());

        assertThat(describe().tableName()).isEqualTo("meditrack_notifications");
    }

    @Test
    void reportsDownWhenTheTableDoesNotExist() {
        assertThat(new NoticeTableHealthIndicator(dynamoDb, "missing_table").health().getStatus())
                .isEqualTo(Status.DOWN);
    }

    private TableDescription describe() {
        return dynamoDb.describeTable(request -> request.tableName(properties.tableName())).table();
    }
}
