package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Answer of the token endpoint, with the field names of OAuth 2.0 (RFC 6749). */
record ServiceTokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("token_type") String tokenType,
        @JsonProperty("expires_in") long expiresIn,
        String scope) {

    /** The token is a credential and stays out of the text form. */
    @Override
    public String toString() {
        return "ServiceTokenResponse[accessToken=***, scope=" + scope + "]";
    }
}
