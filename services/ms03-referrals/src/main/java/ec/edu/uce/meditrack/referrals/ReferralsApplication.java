package ec.edu.uce.meditrack.referrals;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of MS-03 Referral Management.
 *
 * <p>The default in-memory user of Spring Security is excluded: callers are identified by the tokens
 * of Keycloak.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ReferralsApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReferralsApplication.class, args);
    }
}
