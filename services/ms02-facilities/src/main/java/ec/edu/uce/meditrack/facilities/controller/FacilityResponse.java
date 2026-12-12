package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.Facility;

/** The facility as the API shows it (schema Facility of openapi.yaml). */
record FacilityResponse(
        String id,
        String name,
        String networkId,
        String careLevel,
        boolean traumatologyEnabled,
        boolean active) {

    static FacilityResponse from(Facility facility) {
        return new FacilityResponse(
                facility.id(),
                facility.name(),
                facility.networkId(),
                facility.careLevel().name(),
                facility.traumatologyEnabled(),
                facility.active());
    }
}
