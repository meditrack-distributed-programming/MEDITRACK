package ec.edu.uce.meditrack.notifications.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

/** The circuit breaker in front of the download of the Keycloak keys, with a fake Keycloak. */
class CircuitBreakerInterceptorTest {

    private static final MockClientHttpRequest KEYS_REQUEST = new MockClientHttpRequest(
            HttpMethod.GET,
            URI.create("http://keycloak:8080/realms/meditrack/protocol/openid-connect/certs"));

    private FakeKeycloak keycloak;
    private CircuitBreaker breaker;
    private CircuitBreakerInterceptor interceptor;

    @BeforeEach
    void setUp() {
        keycloak = new FakeKeycloak();
        CircuitBreakerProperties settings = new CircuitBreakerProperties(
                10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2));
        breaker = CircuitBreakerInterceptor.keysBreaker(
                CircuitBreakerRegistry.ofDefaults(), settings);
        interceptor = new CircuitBreakerInterceptor(breaker);
    }

    @Test
    void opensWhenMs01CannotBeReached() {
        keycloak.answer = null;
        downloadTimes(10);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void whileOpenItFailsAtOnceWithoutContactingMs01() {
        keycloak.answer = null;
        downloadTimes(10);
        int callsBefore = keycloak.calls;

        assertThatThrownBy(this::download)
                .isInstanceOf(IOException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(keycloak.calls).isEqualTo(callsBefore);
    }

    private ClientHttpResponse download() throws IOException {
        return interceptor.intercept(KEYS_REQUEST, new byte[0], keycloak);
    }

    private void downloadTimes(int times) {
        for (int i = 0; i < times; i++) {
            try {
                download();
            } catch (IOException expected) {
                // Counted by the breaker
            }
        }
    }

    /** Answers with a status, or with no answer at all when the status is null. */
    private static final class FakeKeycloak implements ClientHttpRequestExecution {

        private HttpStatus answer = HttpStatus.OK;
        private int calls;

        @Override
        public ClientHttpResponse execute(
                HttpRequest request, byte[] body) throws IOException {
            calls++;
            if (answer == null) {
                throw new HttpConnectTimeoutException("Keycloak did not answer");
            }
            return new MockClientHttpResponse(new byte[0], answer);
        }
    }
}
