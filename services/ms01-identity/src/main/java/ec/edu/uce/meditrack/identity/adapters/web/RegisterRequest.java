package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Body of a patient registration: the account and the data of the patient profile that the
 * registration Saga creates in MS-11 (US-63). There is no role field: the role is always PATIENT.
 */
record RegisterRequest(
        @Schema(example = "patient.demo1", description = "3 to 20 characters, starting with a letter")
        String username,
        @Schema(description = "Must meet the password policy of Active Directory")
        String password,
        @Schema(example = "someone+patient1@example.com", description = "Receives the link")
        String email,
        @JsonProperty("given_name") @Schema(example = "Ana")
        String givenName,
        @JsonProperty("family_name") @Schema(example = "Torres")
        String familyName,
        @JsonProperty("national_id") @Schema(example = "1712345678", description = "10 digits")
        String nationalId,
        @JsonProperty("birth_date") @Schema(example = "1990-03-14", description = "Not in the future")
        String birthDate,
        @Schema(example = "FEMALE", allowableValues = {"FEMALE", "MALE"})
        String sex,
        @JsonProperty("home_facility_id")
        @Schema(example = "center-a", description = "A facility of the catalog of MS-02")
        String homeFacilityId) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", password=***, email=***, "
                + "nationalId=***]";
    }
}
