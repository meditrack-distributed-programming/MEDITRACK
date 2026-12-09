package ec.edu.uce.meditrack.identity.adapters.web;

import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * HTTP security: only the health endpoints, the sign-in and session endpoints, the public keys and the API
 * description are public and everything else is denied. Each new endpoint has to be opened explicitly.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // No server session. The only cookie (the refresh session) is SameSite=Strict, so the
                // browser never sends it from another site, and CORS keeps other sites from reading
                // the answer
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // Lets an unexpected failure keep its status instead of turning into 401
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        // The session cookie is checked inside the request
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
                        // Patient self-registration and the link of the verification email
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/verify").permitAll()
                        // The client authenticates inside the request
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/token").permitAll()
                        // Public keys that let other services verify the tokens
                        .requestMatchers(HttpMethod.GET, "/.well-known/jwks.json").permitAll()
                        .requestMatchers(
                                "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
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
        // X-MediTrack-Client marks the desktop client, which keeps its session without the cookie
        cors.setAllowedHeaders(
                List.of("Authorization", "Content-Type", LoginController.CLIENT_HEADER));
        // Access tokens travel in the Authorization header; only the refresh session uses a cookie,
        // which the browser sends to the listed origins only
        cors.setAllowCredentials(true);
        cors.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
