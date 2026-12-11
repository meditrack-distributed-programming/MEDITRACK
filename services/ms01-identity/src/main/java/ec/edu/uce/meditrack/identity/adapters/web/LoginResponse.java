package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Body of a successful login. The tokens never appear in the text form. */
record LoginResponse(
        @JsonProperty("access_token") @Schema(description = "Signed JWT") String accessToken,
        @JsonProperty("token_type") @Schema(example = "Bearer") String tokenType,
        @JsonProperty("expires_in") @Schema(description = "Seconds", example = "900")
                long expiresIn,
        @JsonProperty("username") @Schema(description = "Signed-in user, in lowercase")
                String username,
        // Only for native clients; the web client gets the session in an HttpOnly cookie
        @JsonProperty("refresh_token")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "Session token, only with the header X-MediTrack-Client: native")
                String refreshToken) {

    @Override
    public String toString() {
        return "LoginResponse[accessToken=***, tokenType=" + tokenType + ", expiresIn=" + expiresIn
                + ", username=" + username + ", refreshToken=***]";
    }
}
