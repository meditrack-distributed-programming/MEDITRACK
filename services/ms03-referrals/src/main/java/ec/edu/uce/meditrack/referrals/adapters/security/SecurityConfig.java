package ec.edu.uce.meditrack.referrals.adapters.security;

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
 * HTTP security, as written in the contract ({@code openapi.yaml}): the health endpoints and the API
 * description are public; the referrals are for the four roles that take part in them (physician,
 * the two coordinators and the patient); ADMIN and SUPERVISOR have no access; service tokens have
 * none either. A missing or invalid token answers 401; a valid token of another role answers 403.
 *
 * <p>This is the first line of defence. Which facility a coordinator belongs to and which referrals a
 * person may see are rules of the use cases, not of this class.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    private static final String[] ROLES_WITH_ACCESS = {
        "ORIGINATING_PHYSICIAN", "ORIGINATING_COORDINATOR", "RECEIVING_COORDINATOR", "PATIENT"
    };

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
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/referrals", "/api/v1/referrals/search",
                                "/api/v1/referrals/*")
                        .hasAnyRole(ROLES_WITH_ACCESS)
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/referrals", "/api/v1/referrals/*/receive",
                                "/api/v1/referrals/*/accept", "/api/v1/referrals/*/return",
                                "/api/v1/referrals/*/resubmit", "/api/v1/referrals/*/close")
                        .hasAnyRole(ROLES_WITH_ACCESS)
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
        cors.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // Tokens travel in the Authorization header, never in cookies
        cors.setAllowCredentials(false);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
