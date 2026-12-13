package ec.edu.uce.meditrack.referrals.domain;

import java.util.UUID;

/** There is no referral with that id. */
public class ReferralNotFoundException extends RuntimeException {

    public ReferralNotFoundException(UUID id) {
        super("Referral " + id + " does not exist");
    }
}
