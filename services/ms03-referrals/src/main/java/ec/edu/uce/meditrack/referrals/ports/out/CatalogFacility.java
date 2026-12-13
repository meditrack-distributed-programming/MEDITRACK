package ec.edu.uce.meditrack.referrals.ports.out;

import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import java.util.Objects;

/**
 * What this service needs to know about a facility of the catalog.
 *
 * @param networkId facilities with the same value belong to the same network
 * @param traumatologyEnabled true when the facility can receive traumatology referrals
 */
public record CatalogFacility(
        FacilityId id, String networkId, boolean active, boolean traumatologyEnabled) {

    public CatalogFacility {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(networkId, "networkId");
    }

    /** True when a referral may be sent to this facility. */
    public boolean canReceiveReferrals() {
        return active && traumatologyEnabled;
    }
}
