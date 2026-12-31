package ec.edu.uce.meditrack.identity.adapters.scheduling;

import ec.edu.uce.meditrack.identity.ports.in.CleanExpiredRegistrationsUseCase;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the cleanup of expired registrations at a fixed pause between rounds, one at a time. */
class RegistrationCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(RegistrationCleanupScheduler.class);
    private static final String CORRELATION_LOG_KEY = "correlation_id";

    private final CleanExpiredRegistrationsUseCase cleanup;

    RegistrationCleanupScheduler(CleanExpiredRegistrationsUseCase cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "${meditrack.registration.cleanup-interval:15m}",
            initialDelayString = "${meditrack.registration.cleanup-interval:15m}")
    void clean() {
        // One correlation id per round: MS-01 sends it to MS-11, so both logs show the same round
        MDC.put(CORRELATION_LOG_KEY, "cleanup-" + UUID.randomUUID());
        try {
            int removed = cleanup.cleanExpired();
            if (removed > 0) {
                log.atInfo()
                        .addKeyValue("event", "expired_registrations_removed")
                        .addKeyValue("count", removed)
                        .log("Expired registrations removed");
            }
        } catch (RuntimeException e) {
            // The next round tries again; nothing was lost
            log.atWarn()
                    .addKeyValue("event", "registration_cleanup_failed")
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("Registration cleanup round failed");
        } finally {
            MDC.remove(CORRELATION_LOG_KEY);
        }
    }
}
