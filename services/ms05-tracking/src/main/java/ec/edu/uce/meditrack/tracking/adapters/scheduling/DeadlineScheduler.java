package ec.edu.uce.meditrack.tracking.adapters.scheduling;

import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines;
import ec.edu.uce.meditrack.tracking.ports.in.CheckDeadlines.CheckResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Runs the deadline check once a minute (configurable), one check at a time. */
class DeadlineScheduler {

    private static final Logger log = LoggerFactory.getLogger(DeadlineScheduler.class);

    private final CheckDeadlines checkDeadlines;

    DeadlineScheduler(CheckDeadlines checkDeadlines) {
        this.checkDeadlines = checkDeadlines;
    }

    @Scheduled(
            initialDelayString = "${meditrack.deadlines.check-every:1m}",
            fixedDelayString = "${meditrack.deadlines.check-every:1m}")
    void check() {
        try {
            CheckResult result = checkDeadlines.check();
            if (result.raised() > 0 || result.published() > 0) {
                log.atInfo().addKeyValue("event", "deadline_check_done")
                        .addKeyValue("raised", result.raised())
                        .addKeyValue("published", result.published())
                        .log("Deadline alerts raised and sent");
            }
            if (result.deliveryFailed()) {
                log.atWarn().addKeyValue("event", "deadline_alert_delivery_failed")
                        .log("Kafka did not take an alert; it stays pending for the next check");
            }
        } catch (RuntimeException e) {
            // The next check tries again: the alerts already recorded stay, the rest is raised again
            log.atWarn().addKeyValue("event", "deadline_check_failed")
                    .addKeyValue("error", e.getClass().getSimpleName())
                    .log("The deadline check failed");
        }
    }
}
