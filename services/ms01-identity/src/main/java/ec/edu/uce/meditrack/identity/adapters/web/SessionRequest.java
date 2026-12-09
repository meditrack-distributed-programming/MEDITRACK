package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Body that a native client sends to /refresh and /logout. The token never appears in the text form. */
record SessionRequest(
        @JsonProperty("refresh_token")
        @Schema(description = "Session token kept in the secure storage of the device")
        String refreshToken) {

    @Override
    public String toString() {
        return "SessionRequest[refreshToken=***]";
    }
}
