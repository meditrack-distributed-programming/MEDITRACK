package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.domain.DestinationNotAvailableException;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.ReferralType;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;

/**
 * Asks the catalog of MS-02 whether a referral may go from one facility to another and of which
 * type it is. Sending and resending a referral need the same answer, so both use this class.
 */
final class RouteFinder {

    private final FacilityCatalogPort catalog;

    RouteFinder(FacilityCatalogPort catalog) {
        this.catalog = catalog;
    }

    /**
     * @return INTERNAL when both facilities are in the same network, EXTERNAL otherwise
     * @throws InvalidReferralException if the destination is the origin or the origin is unknown
     * @throws DestinationNotAvailableException if the destination cannot receive referrals
     */
    ReferralType typeBetween(FacilityId originId, FacilityId destinationId) {
        if (destinationId.equals(originId)) {
            throw new InvalidReferralException("The destination must differ from the origin");
        }
        CatalogFacility destination = catalog.findById(destinationId)
                .filter(CatalogFacility::canReceiveReferrals)
                .orElseThrow(() -> new DestinationNotAvailableException(
                        "The destination does not exist, is not active or does not offer traumatology"));
        CatalogFacility origin = catalog.findById(originId)
                .orElseThrow(() -> new InvalidReferralException(
                        "The facility of the physician is not in the catalog"));
        return origin.networkId().equals(destination.networkId())
                ? ReferralType.INTERNAL : ReferralType.EXTERNAL;
    }
}
