package ec.edu.uce.meditrack.referrals.query;

/**
 * Where the projector writes. Applying the same change twice, or an older change after a newer one,
 * leaves the read model as it was.
 */
public interface ReadModelWriter {

    /** @throws ReadModelUnavailableException if the read model does not answer */
    void apply(ReferralChange change);
}
