package ec.edu.uce.meditrack.notifications.config;

import jakarta.servlet.DispatcherType;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP security: the health endpoints and the API description are public, the API needs the token
 * of a person with a MediTrack role, the internal API needs a service token with the scope
 * {@code notifications:create}, and everything else is denied. A missing or invalid token answers
 * 401; a valid token without the required role or scope answers 403.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    // The roles that MS-01 gives to people
    private static final String[] PEOPLE = {
        "ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR", "RECEIVING_COORDINATOR",
        "PATIENT", "SUPERVISOR", "ADMIN"
    };

    // The scope that MS-01 gives to the automation client of n8n
    static final String CREATE_NOTICES = "SCOPE_notifications:create";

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
                        .requestMatchers(
                                "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        .requestMatchers("/api/**").hasAnyRole(PEOPLE)
                        .requestMatchers(HttpMethod.POST, "/internal/v1/notices")
                        .hasAuthority(CREATE_NOTICES)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }
}
