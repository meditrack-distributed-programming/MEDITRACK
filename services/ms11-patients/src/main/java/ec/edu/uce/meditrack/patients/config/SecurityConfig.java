package ec.edu.uce.meditrack.patients.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP security of MS-11. The health endpoints are public. A profile and its eligibility can be
 * read by any person with a MediTrack role (the service then checks that a patient reads only their
 * own profile and that staff read only the patients of their facility). Only the coordinators and
 * the ADMIN role can change a profile. Everything else is denied. A missing or invalid token
 * answers 401; a valid token without the required role answers 403.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    // The roles that Keycloak gives to people (the role groups of the directory)
    private static final String[] PEOPLE = {
        "ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR", "RECEIVING_COORDINATOR",
        "PATIENT", "SUPERVISOR", "ADMIN"
    };

    // The people who keep the administrative data of a patient up to date
    private static final String[] EDITORS = {
        "ORIGINATING_COORDINATOR", "RECEIVING_COORDINATOR", "ADMIN"
    };

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        return http
                // No cookies and no server session, so there is nothing a CSRF attack could reuse
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // Lets an unexpected failure keep its status instead of turning into 401
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/patients/*", "/api/v1/patients/*/eligibility")
                        .hasAnyRole(PEOPLE)
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/patients/*")
                        .hasAnyRole(EDITORS)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }
}
