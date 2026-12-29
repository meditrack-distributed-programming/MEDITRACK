package ec.edu.uce.meditrack.notifications.config;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Puts a circuit breaker in front of the download of the public keys of Keycloak.
 *
 * <p>No answer, a timeout or an error of Keycloak (5xx) counts as a failure. While the breaker is
 * open Keycloak is not contacted and the download fails at once. The keys already downloaded stay
 * cached, so tokens signed with them are still accepted; only a token signed with a key that MS-06
 * has not seen yet is refused until Keycloak answers again. There is no retry: the next request
 * that needs the keys tries again.
 */
final class CircuitBreakerInterceptor implements ClientHttpRequestInterceptor {

    static final String KEYS_BREAKER_NAME = "keycloak-keys";

    private final CircuitBreaker breaker;

    CircuitBreakerInterceptor(CircuitBreaker breaker) {
        this.breaker = Objects.requireNonNull(breaker);
    }

    /** Creates (or returns) the breaker of the Keycloak keys with the failures that apply to it. */
    static CircuitBreaker keysBreaker(
            CircuitBreakerRegistry registry, CircuitBreakerProperties settings) {
        CircuitBreakerConfig config = settings.toConfig()
                .recordExceptions(IOException.class)
                .build();
        return registry.circuitBreaker(KEYS_BREAKER_NAME, config);
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        try {
            return breaker.executeCheckedSupplier(() -> failOnServerError(
                    execution.execute(request, body)));
        } catch (CallNotPermittedException e) {
            throw new IOException("Circuit breaker " + breaker.getName() + " is open", e);
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(e);
        }
    }

    /** A 5xx answer means Keycloak is failing, so it is counted like a lost connection. */
    private static ClientHttpResponse failOnServerError(ClientHttpResponse response)
            throws IOException {
        if (response.getStatusCode().is5xxServerError()) {
            int status = response.getStatusCode().value();
            response.close();
            throw new IOException("Keycloak answered " + status);
        }
        return response;
    }
}
