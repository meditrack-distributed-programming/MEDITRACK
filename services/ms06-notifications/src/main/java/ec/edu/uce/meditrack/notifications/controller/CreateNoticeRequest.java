package ec.edu.uce.meditrack.notifications.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** Body of a request to create a notice. */
record CreateNoticeRequest(
        @Schema(description = "Subject (sub) of the access token of the recipient",
                example = "3f1c2a9e-5b7d-4e21-9c4a-1d2e3f4a5b6c")
        @JsonProperty("recipient_id") String recipientId,
        @Schema(description = "Kind of notice, in capitals", example = "WELCOME")
        String type,
        @Schema(description = "Short text, at most 120 characters", example = "Welcome to MediTrack")
        String title,
        @Schema(description = "Full text, at most 2000 characters",
                example = "Your account is active. You can now sign in.")
        String message) {}
