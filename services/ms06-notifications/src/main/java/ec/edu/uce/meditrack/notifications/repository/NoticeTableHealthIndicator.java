package ec.edu.uce.meditrack.notifications.repository;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.TableStatus;

/** Reports the service as down when the notices table cannot be reached or is not active. */
public class NoticeTableHealthIndicator implements HealthIndicator {

    private final DynamoDbClient dynamoDb;
    private final String tableName;

    public NoticeTableHealthIndicator(DynamoDbClient dynamoDb, String tableName) {
        this.dynamoDb = dynamoDb;
        this.tableName = tableName;
    }

    @Override
    public Health health() {
        try {
            TableStatus status = dynamoDb.describeTable(request -> request.tableName(tableName))
                    .table()
                    .tableStatus();
            return status == TableStatus.ACTIVE
                    ? Health.up().build()
                    : Health.down().withDetail("status", status.toString()).build();
        } catch (SdkException e) {
            // The exception is not attached: it can name the account or the address of the table
            return Health.down().withDetail("error", e.getClass().getSimpleName()).build();
        }
    }
}
