package ec.edu.uce.meditrack.patients;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of MS-11 Patient Registry: the administrative profile of each patient (no clinical
 * data) and whether the patient is active before a referral is sent.
 *
 * <p>The default in-memory user of Spring Security is excluded: callers are identified by the tokens
 * of Keycloak.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PatientsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PatientsApplication.class, args);
    }
}
