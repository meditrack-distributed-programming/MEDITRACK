package ec.edu.uce.meditrack.tracking.adapters.security;

import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * HTTP security of MS-05. The health endpoints are public. The list of pending referrals is only for
 * the receiving coordinators, the people who confirm the receipt and review a referral. The
 * questions of RabbitMQ about the live alerts carry the token in their body and are checked by their
 * controller; they are internal and never routed from outside. Everything else is denied. A missing or invalid token answers 401; a valid token without that role answers
 * 403.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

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
                        .requestMatchers(HttpMethod.GET, "/api/v1/tracking/pending")
                        .hasRole("RECEIVING_COORDINATOR")
                        .requestMatchers(HttpMethod.POST, "/internal/v1/mqtt/*").permitAll()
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
        cors.setAllowedMethods(List.of("GET", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization"));
        // Tokens travel in the Authorization header, never in cookies
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
