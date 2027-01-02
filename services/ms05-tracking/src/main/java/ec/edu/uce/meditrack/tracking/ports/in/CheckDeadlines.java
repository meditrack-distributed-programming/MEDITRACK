package ec.edu.uce.meditrack.tracking.ports.in;

/** Raises the alerts of the referrals that waited too long and sends the ones still pending. */
public interface CheckDeadlines {

    CheckResult check();

    /**
     * What one check did.
     *
     * @param raised new alerts recorded now
     * @param published alerts sent now (new or pending from an earlier check)
     * @param deliveryFailed true if the broker did not take an alert; it stays pending for the next check
     */
    record CheckResult(int raised, int published, boolean deliveryFailed) {}
}
