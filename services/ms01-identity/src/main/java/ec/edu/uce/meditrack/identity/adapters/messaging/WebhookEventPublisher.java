package ec.edu.uce.meditrack.identity.adapters.messaging;

import ec.edu.uce.meditrack.identity.domain.EventDeliveryException;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.ports.out.EventPublisherPort;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends each event as JSON to the n8n webhook, with connect and read timeouts. Any answer other than
 * 2xx, or no answer in time, is a failed delivery that the relay retries later.
 */
class WebhookEventPublisher implements EventPublisherPort {

    static final String TOKEN_HEADER = "X-MediTrack-Webhook-Token";

    private final RestClient client;
    private final WebhookProperties properties;

    WebhookEventPublisher(RestClient.Builder builder, WebhookProperties properties) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.connectTimeout());
        requests.setReadTimeout(properties.readTimeout());
        this.client = builder.requestFactory(requests).build();
        this.properties = properties;
    }

    @Override
    public boolean enabled() {
        return !properties.url().isBlank();
    }

    @Override
    public void publish(OutboxEvent event) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("event_id", event.id().toString());
        body.put("event_type", event.type());
        body.put("occurred_at", event.occurredAt().toString());
        body.put("data", event.data());
        try {
            client.post()
                    .uri(properties.url())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(TOKEN_HEADER, properties.token())
                    .header("X-MediTrack-Event-Id", event.id().toString())
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException refused) {
            throw new EventDeliveryException("HTTP " + refused.getStatusCode().value(), refused);
        } catch (RestClientException unreachable) {
            // The type only: the message can contain the address of the webhook
            throw new EventDeliveryException(
                    unreachable.getClass().getSimpleName(), unreachable);
        }
    }
}
