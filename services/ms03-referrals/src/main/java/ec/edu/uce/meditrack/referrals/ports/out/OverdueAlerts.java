package ec.edu.uce.meditrack.referrals.ports.out;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** The alerts of the referrals that nobody received in time. */
public interface OverdueAlerts {

    /**
     * Records an alert for every submitted referral that has waited longer than the window and has no
     * alert for its current version yet, and returns only those new alerts. Calling it again finds
     * nothing new, so an alert is never raised twice.
     *
     * @throws ReferralStoreUnavailableException if the database does not answer
     */
    List<OverdueAlert> raiseDue(Instant now, Duration window);
}
