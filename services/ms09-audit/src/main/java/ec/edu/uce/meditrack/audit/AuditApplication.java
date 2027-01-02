package ec.edu.uce.meditrack.audit;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of MS-09 Audit: the trail of who did what, to which resource and when. It reads the
 * business events that the other services publish on Kafka and keeps each one as a row that is never
 * changed, and lets the auditors read it. It keeps no clinical data.
 *
 * <p>The default in-memory user of Spring Security is excluded: callers are identified by the tokens
 * of Keycloak.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class AuditApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuditApplication.class, args);
    }
}
