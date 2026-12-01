package ec.edu.uce.meditrack.notifications.repository;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the notice store.
 *
 * @param tableName name of the DynamoDB table
 * @param region AWS region of the table
 * @param endpoint address of DynamoDB Local; empty in AWS, where the SDK finds the regional endpoint
 * @param createTable whether the service creates the table when it is missing; only for DynamoDB
 *     Local, because Terraform creates it in AWS
 * @param attemptTimeout time limit of one call attempt
 * @param callTimeout time limit of a call, retries included
 */
@ConfigurationProperties("meditrack.notices")
public record NoticeTableProperties(
        @DefaultValue("meditrack_notifications") String tableName,
        @DefaultValue("us-east-1") String region,
        URI endpoint,
        @DefaultValue("false") boolean createTable,
        @DefaultValue("2s") Duration attemptTimeout,
        @DefaultValue("5s") Duration callTimeout) {

    public boolean isLocal() {
        return endpoint != null;
    }
}
