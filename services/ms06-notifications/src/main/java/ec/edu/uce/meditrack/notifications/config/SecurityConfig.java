package ec.edu.uce.meditrack.notifications.config;

import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.Customizer;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * HTTP security: the health endpoints and the API description are public, the API needs the token
 * of a person with a MediTrack role, the internal API needs a service token with the scope
 * {@code notifications:create}, and everything else is denied. A missing or invalid token answers
 * 401; a valid token without the required role or scope answers 403.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    // The roles that Keycloak gives to people
    private static final String[] PEOPLE = {
        "ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR", "RECEIVING_COORDINATOR",
        "PATIENT", "SUPERVISOR", "ADMIN"
    };

    // The scope that Keycloak gives to the automation client of n8n
    static final String CREATE_NOTICES = "SCOPE_notifications:create";

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        return http
                // No cookies and no server session, so there is nothing a CSRF attack could reuse
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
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

    /**
     * Cross-origin access for the MediTrack clients: the web client in development, the desktop
     * client (app://meditrack) and the deployed web origins. The list comes from
     * {@code MEDITRACK_CORS_ALLOWED_ORIGINS}; no other site can call the API from a browser.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${meditrack.cors.allowed-origins:http://localhost:5173,http://127.0.0.1:5173,http://localhost:4173,app://meditrack}") List<String> origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // Tokens travel in the Authorization header, never in cookies
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
