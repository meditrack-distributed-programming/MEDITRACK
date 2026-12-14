package ec.edu.uce.meditrack.referrals.adapters.scheduling;

import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Looks for referrals that nobody received in time, once a minute. */
class OverdueScheduler {

    private static final Logger log = LoggerFactory.getLogger(OverdueScheduler.class);

    private final RaiseOverdueAlerts alerts;

    OverdueScheduler(RaiseOverdueAlerts alerts) {
        this.alerts = alerts;
    }

    @Scheduled(
            initialDelayString = "${meditrack.overdue.check-interval:1m}",
            fixedDelayString = "${meditrack.overdue.check-interval:1m}")
    void check() {
        try {
            int raised = alerts.raiseDue();
            if (raised > 0) {
                log.atInfo()
                        .addKeyValue("event", "receipt_overdue_raised")
                        .addKeyValue("count", raised)
                        .log("Overdue receipt alerts raised");
            }
        } catch (RuntimeException e) {
            // The next check tries again; no alert was recorded because the transaction rolled back
            log.atWarn()
                    .addKeyValue("event", "receipt_overdue_check_failed")
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("Overdue receipt check failed");
        }
    }
}
