package ec.edu.uce.meditrack.referrals.ports.in;

/** Finds the referrals that nobody received in time and announces each one once. */
public interface RaiseOverdueAlerts {

    /** @return how many new alerts were raised */
    int raiseDue();
}
