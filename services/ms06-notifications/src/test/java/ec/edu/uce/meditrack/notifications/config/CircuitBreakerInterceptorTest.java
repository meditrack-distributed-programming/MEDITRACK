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

/** The circuit breaker in front of the download of the MS-01 keys, with a fake MS-01. */
class CircuitBreakerInterceptorTest {

    private static final MockClientHttpRequest KEYS_REQUEST = new MockClientHttpRequest(
            HttpMethod.GET, URI.create("http://ms01:8081/.well-known/jwks.json"));

    private FakeMs01 ms01;
    private CircuitBreaker breaker;
    private CircuitBreakerInterceptor interceptor;

    @BeforeEach
    void setUp() {
        ms01 = new FakeMs01();
        CircuitBreakerProperties settings = new CircuitBreakerProperties(
                10, 50, Duration.ofSeconds(30), 3, Duration.ofSeconds(2));
        breaker = CircuitBreakerInterceptor.keysBreaker(
                CircuitBreakerRegistry.ofDefaults(), settings);
        interceptor = new CircuitBreakerInterceptor(breaker);
    }

    @Test
    void passesTheKeysThroughWhileMs01Answers() throws IOException {
        ClientHttpResponse response = download();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void opensWhenMs01CannotBeReached() {
        ms01.answer = null;
        downloadTimes(10);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void anErrorOfMs01CountsAsAFailure() {
        ms01.answer = HttpStatus.SERVICE_UNAVAILABLE;

        assertThatThrownBy(this::download).isInstanceOf(IOException.class)
                .hasMessageContaining("503");
        downloadTimes(9);

        assertThat(breaker.getState()).isEqualTo(State.OPEN);
    }

    @Test
    void aClientErrorIsNotAFailureOfMs01() {
        // A wrong address is a configuration mistake, not MS-01 being down
        ms01.answer = HttpStatus.NOT_FOUND;
        downloadTimes(20);

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void whileOpenItFailsAtOnceWithoutContactingMs01() {
        ms01.answer = null;
        downloadTimes(10);
        int callsBefore = ms01.calls;

        assertThatThrownBy(this::download)
                .isInstanceOf(IOException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(ms01.calls).isEqualTo(callsBefore);
    }

    private ClientHttpResponse download() throws IOException {
        return interceptor.intercept(KEYS_REQUEST, new byte[0], ms01);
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
    private static final class FakeMs01 implements ClientHttpRequestExecution {

        private HttpStatus answer = HttpStatus.OK;
        private int calls;

        @Override
        public ClientHttpResponse execute(
                HttpRequest request, byte[] body) throws IOException {
            calls++;
            if (answer == null) {
                throw new HttpConnectTimeoutException("MS-01 did not answer");
            }
            return new MockClientHttpResponse(new byte[0], answer);
        }
    }
}
