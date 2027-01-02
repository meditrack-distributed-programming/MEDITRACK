package ec.edu.uce.meditrack.tracking.adapters.web;

import ec.edu.uce.meditrack.tracking.domain.AlertReader;
import ec.edu.uce.meditrack.tracking.ports.in.AuthorizeLiveAlerts;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Answers the questions of RabbitMQ about the live alerts (its HTTP authorization backend). RabbitMQ
 * checks its own users first, such as the one MS-05 publishes with; for anyone else it asks here.
 * A receiving coordinator connects with the id of their facility as the user name and their
 * Keycloak token as the password. Every answer is {@code allow} or {@code deny}.
 *
 * <p>Only the broker calls these paths, inside the private network: the proxy of the web client
 * answers 403 to {@code /internal/} and the load balancer has no route to it.
 */
@RestController
@RequestMapping(value = "/internal/v1/mqtt", produces = MediaType.TEXT_PLAIN_VALUE)
class BrokerAccessController {

    private static final Logger log = LoggerFactory.getLogger(BrokerAccessController.class);
    static final String ALLOW = "allow";
    static final String DENY = "deny";
    /** RabbitMQ names the queue of an MQTT session after its client id: mqtt-subscription-{client id}qos{n}. */
    private static final String SESSION_QUEUE = "mqtt-subscription-";

    private final AuthorizeLiveAlerts authorize;
    private final JwtDecoder tokens;
    private final String vhost;

    BrokerAccessController(AuthorizeLiveAlerts authorize, JwtDecoder tokens,
            @Value("${meditrack.mqtt.vhost:meditrack}") String vhost) {
        this.authorize = authorize;
        this.tokens = tokens;
        this.vhost = vhost;
    }

    /**
     * A person connects. The token must be valid and belong to a receiving coordinator of the facility
     * in the user name. The client id must start with that facility and a dot, so nobody can take over
     * the session of a coordinator of another facility. The token is never logged.
     */
    @PostMapping("/user")
    String user(@RequestParam String username, @RequestParam String password,
            @RequestParam(name = "client_id", required = false) String clientId) {
        if (clientId == null || !clientId.startsWith(username + ".")) {
            return answer(false, "user", username);
        }
        AlertReader reader;
        try {
            Jwt token = tokens.decode(password);
            List<String> roles = token.getClaimAsStringList("roles");
            reader = new AlertReader(roles == null ? Set.of() : Set.copyOf(roles), token.getClaimAsString("facility_id"));
        } catch (JwtException e) {
            return answer(false, "user", username);
        }
        return answer(authorize.mayConnect(username, reader), "user", username);
    }

    /** Only the virtual host of MediTrack. */
    @PostMapping("/vhost")
    String vhost(@RequestParam String username, @RequestParam String vhost) {
        return answer(this.vhost.equals(vhost), "vhost", username);
    }

    /**
     * The broker objects a subscription needs: the session queues of the own client ids (to create,
     * fill and read them) and reading from the exchange of the MQTT topics.
     */
    @PostMapping("/resource")
    String resource(@RequestParam String username, @RequestParam String resource, @RequestParam String name,
            @RequestParam String permission) {
        boolean ownQueue = "queue".equals(resource) && name.startsWith(SESSION_QUEUE + username + ".");
        boolean readTopics = "exchange".equals(resource) && "amq.topic".equals(name) && "read".equals(permission);
        return answer(ownQueue || readTopics, "resource", username);
    }

    /** Reading one topic: only the channel of the own facility; a coordinator never publishes. */
    @PostMapping("/topic")
    String topic(@RequestParam String username, @RequestParam String permission,
            @RequestParam(name = "routing_key") String routingKey) {
        boolean allowed = "read".equals(permission) && authorize.mayRead(username, mqttTopic(routingKey));
        return answer(allowed, "topic", username);
    }

    /** RabbitMQ turns the levels of an MQTT topic (a/b) into the words of a routing key (a.b) and back. */
    static String mqttTopic(String routingKey) {
        StringBuilder topic = new StringBuilder(routingKey.length());
        for (char c : routingKey.toCharArray()) {
            topic.append(c == '.' ? '/' : c == '/' ? '.' : c);
        }
        return topic.toString();
    }

    private static String answer(boolean allowed, String check, String username) {
        if (!allowed) {
            log.atInfo().addKeyValue("event", "mqtt_access_denied")
                    .addKeyValue("check", check)
                    .addKeyValue("mqtt_user", username)
                    .log("The broker was told to refuse a live alert access");
        }
        return allowed ? ALLOW : DENY;
    }
}
