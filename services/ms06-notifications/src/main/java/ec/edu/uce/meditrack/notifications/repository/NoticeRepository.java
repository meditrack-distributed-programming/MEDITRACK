package ec.edu.uce.meditrack.notifications.repository;

import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryResponse;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;

/**
 * Reads and updates the notices in DynamoDB. Every operation names the recipient, which is the
 * partition key, so one person cannot reach the notices of another. See {@link NoticeTable}.
 */
@Repository
public class NoticeRepository {

    static final String ITEM_PREFIX = "notice#";

    private final DynamoDbClient dynamoDb;
    private final String tableName;

    NoticeRepository(DynamoDbClient dynamoDb, NoticeTableProperties properties) {
        this.dynamoDb = dynamoDb;
        this.tableName = properties.tableName();
    }

    /**
     * Returns the notices of a person, newest first.
     *
     * @param limit largest number of notices in the page
     * @param afterId identifier of the last notice already received, or {@code null} to start
     */
    public NoticePage findByRecipient(String recipientId, int limit, String afterId) {
        QueryRequest.Builder query = QueryRequest.builder()
                .tableName(tableName)
                // The prefix leaves out the duplicate guards, which share the partition
                .keyConditionExpression(
                        "recipient_id = :recipient AND begins_with(item_key, :prefix)")
                .expressionAttributeValues(Map.of(
                        ":recipient", text(recipientId),
                        ":prefix", text(ITEM_PREFIX)))
                // Newest first: the identifiers are ordered by time
                .scanIndexForward(false)
                // A notice just marked as read must be listed as read
                .consistentRead(true)
                // One more than asked, to know whether another page exists
                .limit(limit + 1);
        if (afterId != null) {
            query.exclusiveStartKey(key(recipientId, afterId));
        }
        try {
            QueryResponse response = dynamoDb.query(query.build());
            List<Notice> found = response.items().stream().map(NoticeRepository::toNotice).toList();
            if (found.size() > limit) {
                List<Notice> page = found.subList(0, limit);
                return new NoticePage(page, page.getLast().id());
            }
            // DynamoDB can also stop early because of the size of the answer
            boolean cutShort = response.hasLastEvaluatedKey() && !found.isEmpty();
            return new NoticePage(found, cutShort ? found.getLast().id() : null);
        } catch (SdkException e) {
            throw new NoticeStoreUnavailableException(e);
        }
    }

    /**
     * Marks a notice as read. The first date is kept when the notice was already read.
     *
     * @return the notice, or empty when this person has no notice with that identifier
     */
    public Optional<Notice> markAsRead(String recipientId, String noticeId, Instant readAt) {
        try {
            Map<String, AttributeValue> updated = dynamoDb.updateItem(request -> request
                            .tableName(tableName)
                            .key(key(recipientId, noticeId))
                            .updateExpression("SET read_at = if_not_exists(read_at, :read_at)")
                            // Without this condition an update would create a missing item
                            .conditionExpression("attribute_exists(item_key)")
                            .expressionAttributeValues(Map.of(":read_at", text(readAt.toString())))
                            .returnValues(ReturnValue.ALL_NEW))
                    .attributes();
            return Optional.of(toNotice(updated));
        } catch (ConditionalCheckFailedException missing) {
            return Optional.empty();
        } catch (SdkException e) {
            throw new NoticeStoreUnavailableException(e);
        }
    }

    private static Map<String, AttributeValue> key(String recipientId, String noticeId) {
        return Map.of(
                NoticeTable.PARTITION_KEY, text(recipientId),
                NoticeTable.SORT_KEY, text(ITEM_PREFIX + noticeId));
    }

    private static Notice toNotice(Map<String, AttributeValue> item) {
        AttributeValue readAt = item.get("read_at");
        return new Notice(
                item.get(NoticeTable.SORT_KEY).s().substring(ITEM_PREFIX.length()),
                item.get(NoticeTable.PARTITION_KEY).s(),
                item.get("type").s(),
                item.get("title").s(),
                item.get("message").s(),
                Instant.parse(item.get("created_at").s()),
                readAt == null ? null : Instant.parse(readAt.s()));
    }

    private static AttributeValue text(String value) {
        return AttributeValue.fromS(value);
    }
}
