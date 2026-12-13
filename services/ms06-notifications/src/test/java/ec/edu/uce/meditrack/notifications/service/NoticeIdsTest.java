package ec.edu.uce.meditrack.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Identifiers of notices: UUID version 7, ordered by time and unique. */
class NoticeIdsTest {

    private static final Instant EARLIER = Instant.parse("2026-11-29T15:00:00.000Z");
    private static final Instant LATER = Instant.parse("2026-11-29T15:00:00.001Z");

    @Test
    void sortsALaterNoticeAfterAnEarlierOne() {
        for (int i = 0; i < 100; i++) {
            assertThat(NoticeIds.next(LATER)).isGreaterThan(NoticeIds.next(EARLIER));
        }
    }
}
