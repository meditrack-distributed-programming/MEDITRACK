package ec.edu.uce.meditrack.notifications.config;

import ec.edu.uce.meditrack.notifications.repository.DynamoDbNoticeRepository;
import ec.edu.uce.meditrack.notifications.repository.NoticeRepository;
import ec.edu.uce.meditrack.notifications.repository.NoticeTable;
import ec.edu.uce.meditrack.notifications.repository.NoticeTableHealthIndicator;
import ec.edu.uce.meditrack.notifications.repository.NoticeTableProperties;
import ec.edu.uce.meditrack.notifications.repository.ResilientNoticeRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

/** Builds the DynamoDB client. No call is made until the service needs the table. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NoticeTableProperties.class)
class DynamoDbConfiguration {

    @Bean(destroyMethod = "close")
    DynamoDbClient dynamoDbClient(NoticeTableProperties properties) {
        DynamoDbClientBuilder builder = DynamoDbClient.builder()
                .region(Region.of(properties.region()))
                .httpClient(UrlConnectionHttpClient.builder()
                        .connectionTimeout(properties.attemptTimeout())
                        .socketTimeout(properties.attemptTimeout())
                        .build())
                .overrideConfiguration(override -> override
                        .apiCallAttemptTimeout(properties.attemptTimeout())
                        .apiCallTimeout(properties.callTimeout()));
        if (properties.isLocal()) {
            // DynamoDB Local accepts any credentials; these are not secrets
            builder.endpointOverride(properties.endpoint())
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("local", "local")));
        } else {
            // In AWS the role of the instance provides temporary credentials
            builder.credentialsProvider(DefaultCredentialsProvider.builder().build());
        }
        return builder.build();
    }

    @Bean
    ApplicationRunner noticeTableCreator(
            DynamoDbClient dynamoDbClient, NoticeTableProperties properties) {
        return arguments -> {
            if (properties.createTable()) {
                NoticeTable.createIfMissing(dynamoDbClient, properties.tableName());
            }
        };
    }

    /** The DynamoDB repository behind its circuit breaker; the service receives the decorated one. */
    @Bean
    NoticeRepository noticeRepository(DynamoDbClient dynamoDbClient,
            NoticeTableProperties properties, CircuitBreakerRegistry breakers,
            CircuitBreakerProperties breakerSettings) {
        return new ResilientNoticeRepository(
                new DynamoDbNoticeRepository(dynamoDbClient, properties),
                ResilientNoticeRepository.breaker(breakers, breakerSettings.toConfig()));
    }

    @Bean
    NoticeTableHealthIndicator noticeTableHealthIndicator(
            DynamoDbClient dynamoDbClient, NoticeTableProperties properties) {
        return new NoticeTableHealthIndicator(dynamoDbClient, properties.tableName());
    }
}
