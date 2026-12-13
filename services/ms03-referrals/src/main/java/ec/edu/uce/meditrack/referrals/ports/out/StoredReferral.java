package ec.edu.uce.meditrack.referrals.ports.out;

import ec.edu.uce.meditrack.referrals.domain.Referral;
import java.util.Objects;

/**
 * A referral as it was read from the store, with the lock version to give back when it is saved.
 *
 * @param lockVersion changes every time the store saves the referral; it is not the business version
 */
public record StoredReferral(Referral referral, long lockVersion) {

    public StoredReferral {
        Objects.requireNonNull(referral, "referral");
    }
}
