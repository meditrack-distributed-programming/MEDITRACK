package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Body of a patient registration. There is no role field: the role is always PATIENT. */
record RegisterRequest(
        @Schema(example = "patient.demo1", description = "3 to 20 characters, starting with a letter")
        String username,
        @Schema(description = "Must meet the password policy of Active Directory")
        String password,
        @Schema(example = "someone+patient1@example.com", description = "Receives the link")
        String email,
        @JsonProperty("given_name") @Schema(example = "Ana", description = "Optional")
        String givenName,
        @JsonProperty("family_name") @Schema(example = "Torres", description = "Optional")
        String familyName) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", password=***, email=***]";
    }
}
