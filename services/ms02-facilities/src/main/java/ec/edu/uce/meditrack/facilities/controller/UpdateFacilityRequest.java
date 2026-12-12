package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.CareLevel;
import ec.edu.uce.meditrack.facilities.model.FacilityChanges;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Body of PATCH /api/v1/facilities/{id} (schema UpdateFacilityRequest of openapi.yaml). Every field
 * is optional; a field that is not sent is not changed. A field named {@code id} is rejected because
 * the id never changes.
 */
record UpdateFacilityRequest(
        @Size(max = 120) @Pattern(regexp = ".*\\S.*") String name,
        @Size(max = 40) @Pattern(regexp = ".*\\S.*") String networkId,
        CareLevel careLevel,
        Boolean traumatologyEnabled,
        Boolean active) {

    FacilityChanges toModel() {
        return new FacilityChanges(name, networkId, careLevel, traumatologyEnabled, active);
    }
}
