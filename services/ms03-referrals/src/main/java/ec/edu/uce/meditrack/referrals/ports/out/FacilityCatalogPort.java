package ec.edu.uce.meditrack.referrals.ports.out;

import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import java.util.Optional;

/**
 * The catalog of facilities, which belongs to MS-02. A referral is never sent to a destination the
 * catalog does not confirm.
 */
public interface FacilityCatalogPort {

    /**
     * Looks a facility up.
     *
     * @return the facility, or empty when the catalog has no facility with that id
     * @throws FacilityCatalogUnavailableException if the catalog does not answer in time
     */
    Optional<CatalogFacility> findById(FacilityId id);
}
