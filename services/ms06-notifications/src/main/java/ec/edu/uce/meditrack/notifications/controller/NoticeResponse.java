package ec.edu.uce.meditrack.notifications.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import ec.edu.uce.meditrack.notifications.model.Notice;
import java.time.Instant;

/** A notice as the API shows it. The recipient is left out: it is always the caller. */
record NoticeResponse(
        String id,
        String type,
        String title,
        String message,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("read_at") Instant readAt) {

    static NoticeResponse from(Notice notice) {
        return new NoticeResponse(
                notice.id(),
                notice.type(),
                notice.title(),
                notice.message(),
                notice.createdAt(),
                notice.readAt());
    }
}
