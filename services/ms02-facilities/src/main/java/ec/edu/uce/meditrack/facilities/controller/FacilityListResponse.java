package ec.edu.uce.meditrack.facilities.controller;

import ec.edu.uce.meditrack.facilities.model.Facility;
import java.util.List;

/** The list as the API shows it (schema FacilityList of openapi.yaml). */
record FacilityListResponse(List<FacilityResponse> items) {

    static FacilityListResponse from(List<Facility> facilities) {
        return new FacilityListResponse(facilities.stream().map(FacilityResponse::from).toList());
    }
}
