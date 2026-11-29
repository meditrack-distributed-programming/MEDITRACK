package ec.edu.uce.meditrack.identity.adapters.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** Body of the login request. The password never appears in the text form. */
record LoginRequest(
        @Schema(description = "Active Directory user name", example = "physician01") String username,
        @Schema(description = "Active Directory password", format = "password") String password) {

    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}
