package ec.edu.uce.meditrack.notifications.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import ec.edu.uce.meditrack.notifications.model.Notice;
import java.time.Instant;

/** A created notice as the internal API shows it, with its recipient. */
record CreatedNoticeResponse(
        String id,
        @JsonProperty("recipient_id") String recipientId,
        String type,
        String title,
        String message,
        @JsonProperty("created_at") Instant createdAt) {

    static CreatedNoticeResponse from(Notice notice) {
        return new CreatedNoticeResponse(
                notice.id(),
                notice.recipientId(),
                notice.type(),
                notice.title(),
                notice.message(),
                notice.createdAt());
    }
}
