package ec.edu.uce.meditrack.referrals.adapters.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.referrals.adapters.catalog.CatalogProperties.CircuitBreakerSettings;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreaker.State;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Queue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The retry and the circuit breaker in front of MS-02, with a fake catalog that fails on demand. */
class ResilientFacilityCatalogTest {

    private static final FacilityId HOSPITAL = new FacilityId("hospital-b");
    // The agreed values, except the open time, shortened so the test does not wait 30 s
    private static final Duration WAIT_IN_OPEN = Duration.ofMillis(100);

    private FakeCatalog fake;
    private CircuitBreaker breaker;
    private ResilientFacilityCatalog catalog;

    @BeforeEach
    void setUp() {
        fake = new FakeCatalog();
        breaker = ResilientFacilityCatalog.breaker(CircuitBreakerRegistry.ofDefaults(),
                new CircuitBreakerSettings(10, 50, WAIT_IN_OPEN, 3, Duration.ofSeconds(2)));
        catalog = new ResilientFacilityCatalog(fake, breaker);
    }

    @Test
    void triesOnceMoreWhenMs02IsNotReachableAndUsesTheSecondAnswer() {
        fake.willFail(notReachable());

        assertThat(catalog.findById(HOSPITAL)).isPresent();
        assertThat(fake.calls).isEqualTo(2);
    }

    @Test
    void givesUpAfterTheSecondTry() {
        fake.willFail(notReachable(), notReachable(), notReachable());

        assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                .isInstanceOf(FacilityCatalogUnavailableException.class);
        assertThat(fake.calls).isEqualTo(2);
    }

    @Test
    void neverTriesAgainAfterATimeoutOrARefusal() {
        fake.willFail(new RestFacilityCatalog.TimedOut("slow", null));
        assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                .isInstanceOf(FacilityCatalogUnavailableException.class);
        assertThat(fake.calls).isEqualTo(1);

        fake.willFail(new RestFacilityCatalog.Refused("403", null));
        assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                .isInstanceOf(FacilityCatalogUnavailableException.class);
        assertThat(fake.calls).isEqualTo(2);
    }

    @Test
    void opensAfterRepeatedFailuresAndThenFailsAtOnceWithoutCallingMs02() {
        failTimes(10);
        assertThat(breaker.getState()).isEqualTo(State.OPEN);
        int callsBefore = fake.calls;

        assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                .isInstanceOf(FacilityCatalogUnavailableException.class)
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(fake.calls).isEqualTo(callsBefore);
    }

    @Test
    void refusalsOfMs02NeverOpenTheBreaker() {
        for (int i = 0; i < 20; i++) {
            fake.willFail(new RestFacilityCatalog.Refused("403", null));
            assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                    .isInstanceOf(FacilityCatalogUnavailableException.class);
        }

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    @Test
    void closesAgainWhenTheTestCallsSucceedAfterTheWait() throws InterruptedException {
        failTimes(10);
        Thread.sleep(WAIT_IN_OPEN.multipliedBy(2).toMillis());

        for (int i = 0; i < 3; i++) {
            assertThat(catalog.findById(HOSPITAL)).isPresent();
        }

        assertThat(breaker.getState()).isEqualTo(State.CLOSED);
    }

    private void failTimes(int times) {
        for (int i = 0; i < times; i++) {
            fake.willFail(new RestFacilityCatalog.TimedOut("slow", null));
            assertThatThrownBy(() -> catalog.findById(HOSPITAL))
                    .isInstanceOf(FacilityCatalogUnavailableException.class);
        }
    }

    private static FacilityCatalogUnavailableException notReachable() {
        return new FacilityCatalogUnavailableException("not reachable", null);
    }

    /** Fails with the failures it is given, one per call; when none is left it answers. */
    private static final class FakeCatalog implements FacilityCatalogPort {

        private final Queue<FacilityCatalogUnavailableException> failures = new ArrayDeque<>();
        private int calls;

        void willFail(FacilityCatalogUnavailableException... next) {
            failures.clear();
            failures.addAll(java.util.List.of(next));
        }

        @Override
        public Optional<CatalogFacility> findById(FacilityId id) {
            calls++;
            FacilityCatalogUnavailableException failure = failures.poll();
            if (failure != null) {
                throw failure;
            }
            return Optional.of(new CatalogFacility(id, "network-north", true, true));
        }
    }
}
