package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.CareLevel;
import ec.edu.uce.meditrack.facilities.model.NewFacility;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of POST /api/v1/facilities (schema CreateFacilityRequest of openapi.yaml). */
record CreateFacilityRequest(
        @NotNull @Size(min = 3, max = 40) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") String id,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 40) String networkId,
        @NotNull CareLevel careLevel,
        @NotNull Boolean traumatologyEnabled) {

    NewFacility toModel() {
        return new NewFacility(id, name, networkId, careLevel, traumatologyEnabled);
    }
}
