package ec.edu.uce.meditrack.notifications.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import java.util.List;

/** One page of the inbox; {@code next_cursor} is {@code null} on the last page. */
record NoticeListResponse(
        List<NoticeResponse> items, @JsonProperty("next_cursor") String nextCursor) {

    static NoticeListResponse from(NoticePage page) {
        return new NoticeListResponse(
                page.notices().stream().map(NoticeResponse::from).toList(), page.nextCursor());
    }
}
