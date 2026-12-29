package ec.edu.uce.meditrack.facilities.config;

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
 * description are public; the catalog can be read by any person with a MediTrack role or by a service
 * token with the scope {@code facilities:read}; only the ADMIN role can change it; everything else is
 * denied. A missing or invalid token answers 401; a valid token without the required role or scope
 * answers 403.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    // The roles that Keycloak gives to people (the role groups of the directory)
    private static final String[] PEOPLE = {
        "ROLE_ORIGINATING_PHYSICIAN", "ROLE_ORIGINATING_COORDINATOR", "ROLE_RECEIVING_COORDINATOR",
        "ROLE_PATIENT", "ROLE_SUPERVISOR", "ROLE_ADMIN"
    };

    // The scope that Keycloak gives to clients that only read the catalog, such as the n8n workflow
    static final String READ_FACILITIES = "SCOPE_facilities:read";

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        String[] readers = new String[PEOPLE.length + 1];
        System.arraycopy(PEOPLE, 0, readers, 0, PEOPLE.length);
        readers[PEOPLE.length] = READ_FACILITIES;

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
                                "/api/v1/facilities", "/api/v1/facilities/*")
                        .hasAnyAuthority(readers)
                        .requestMatchers(HttpMethod.POST, "/api/v1/facilities").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/facilities/*").hasRole("ADMIN")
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
