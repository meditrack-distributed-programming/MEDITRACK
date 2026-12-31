package ec.edu.uce.meditrack.patients.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Recognizes MS-01 on the internal API by the service token both services share (the secret
 * meditrack-env/ms11-internal), the same way MS-01 is recognized by n8n. The comparison takes the
 * same time whatever the token sent, so it cannot be guessed character by character. Without a
 * configured token nobody is recognized and the internal API answers 401 to every request.
 */
final class InternalTokenFilter extends OncePerRequestFilter {

    static final String ROLE = "REGISTRATION_SAGA";
    private static final String BEARER = "Bearer ";

    private final byte[] expected;

    InternalTokenFilter(String token) {
        this.expected = token == null || token.isBlank()
                ? null
                : token.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (expected != null && header != null && header.startsWith(BEARER)) {
            byte[] sent = header.substring(BEARER.length()).getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expected, sent)) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                        "service:ms01", null, List.of(new SimpleGrantedAuthority("ROLE_" + ROLE))));
                SecurityContextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }
}
