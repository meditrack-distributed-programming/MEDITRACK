package ec.edu.uce.meditrack.identity.adapters.messaging;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Receiver of the outbox events.
 *
 * @param url address of the n8n webhook; empty keeps the events waiting in the outbox
 * @param token shared secret sent in the header {@code X-MediTrack-Webhook-Token}; taken from a
 *     secret, never from Git
 * @param connectTimeout limit to open the connection
 * @param readTimeout limit to receive the answer
 * @param pollInterval pause between two rounds of the relay
 */
@ConfigurationProperties("meditrack.outbox.webhook")
public record WebhookProperties(
        @DefaultValue("") String url,
        @DefaultValue("") String token,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout,
        @DefaultValue("5s") Duration pollInterval) {

    /** The token never appears in the text form. */
    @Override
    public String toString() {
        return "WebhookProperties[url=" + url + ", token=***]";
    }
}
