package ec.edu.uce.meditrack.identity.adapters.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Fields of the token request, used to describe it in the API documentation. */
record ServiceTokenForm(
        @JsonProperty("grant_type") @Schema(example = "client_credentials") String grantType,
        String scope,
        @JsonProperty("client_id") String clientId,
        @JsonProperty("client_secret") @Schema(format = "password") String clientSecret) {}
