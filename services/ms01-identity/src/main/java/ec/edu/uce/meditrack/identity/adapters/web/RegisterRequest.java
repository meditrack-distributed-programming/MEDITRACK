package ec.edu.uce.meditrack.identity.adapters.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** Body of a patient registration. There is no role field: the role is always PATIENT. */
record RegisterRequest(
        @Schema(example = "patient.demo1", description = "3 to 20 characters, starting with a letter")
        String username,
        @Schema(description = "Must meet the password policy of Active Directory")
        String password,
        @Schema(example = "someone+patient1@example.com", description = "Receives the link")
        String email) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", password=***, email=***]";
    }
}
