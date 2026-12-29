package ec.edu.uce.meditrack.notifications.repository;

import java.time.Duration;
import java.util.List;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition;
import software.amazon.awssdk.services.dynamodb.model.BillingMode;
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest;
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement;
import software.amazon.awssdk.services.dynamodb.model.KeyType;
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException;
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType;

/**
 * Layout of the notices table. One partition per recipient keeps the notices of a person together.
 *
 * <ul>
 *   <li>Notice: {@code recipient_id} = subject of the access token, {@code item_key} = {@code
 *       notice#<id>}. The identifier is time ordered, so the newest notices are read first.
 *   <li>Duplicate guard: {@code item_key} = {@code dedupe#<key>}, written in the same transaction as
 *       the notice, so a repeated request cannot create a second notice.
 * </ul>
 *
 * <p>The same layout is defined in Terraform ({@code infra/terraform/modules/notifications-table}).
 */
public final class NoticeTable {

    static final String PARTITION_KEY = "recipient_id";
    static final String SORT_KEY = "item_key";
    private static final Duration CREATE_TIMEOUT = Duration.ofSeconds(30);

    private NoticeTable() {}

    /** Creates the table if it does not exist. Used only with DynamoDB Local. */
    public static void createIfMissing(DynamoDbClient dynamoDb, String tableName) {
        try {
            dynamoDb.createTable(definition(tableName));
        } catch (ResourceInUseException alreadyExists) {
            return;
        }
        dynamoDb.waiter().waitUntilTableExists(request -> request.tableName(tableName));
    }

    static CreateTableRequest definition(String tableName) {
        return CreateTableRequest.builder()
                // Creating a table is slower than the reads and writes the client limits are set for
                .overrideConfiguration(override -> override
                        .apiCallTimeout(CREATE_TIMEOUT)
                        .apiCallAttemptTimeout(CREATE_TIMEOUT))
                .tableName(tableName)
                .billingMode(BillingMode.PAY_PER_REQUEST)
                .attributeDefinitions(List.of(
                        attribute(PARTITION_KEY), attribute(SORT_KEY)))
                .keySchema(List.of(
                        KeySchemaElement.builder()
                                .attributeName(PARTITION_KEY).keyType(KeyType.HASH).build(),
                        KeySchemaElement.builder()
                                .attributeName(SORT_KEY).keyType(KeyType.RANGE).build()))
                .build();
    }

    private static AttributeDefinition attribute(String name) {
        return AttributeDefinition.builder()
                .attributeName(name)
                .attributeType(ScalarAttributeType.S)
                .build();
    }
}
