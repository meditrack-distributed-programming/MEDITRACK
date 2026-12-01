package ec.edu.uce.meditrack.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Identifiers of notices: UUID version 7, ordered by time and unique. */
class NoticeIdsTest {

    private static final Instant EARLIER = Instant.parse("2026-11-29T15:00:00.000Z");
    private static final Instant LATER = Instant.parse("2026-11-29T15:00:00.001Z");

    @Test
    void isAUuidOfVersionSevenWithTheStandardVariant() {
        UUID id = UUID.fromString(NoticeIds.next(EARLIER));

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void carriesTheCreationTimeInItsFirstBits() {
        UUID id = UUID.fromString(NoticeIds.next(EARLIER));

        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(EARLIER.toEpochMilli());
    }

    @Test
    void sortsALaterNoticeAfterAnEarlierOne() {
        for (int i = 0; i < 100; i++) {
            assertThat(NoticeIds.next(LATER)).isGreaterThan(NoticeIds.next(EARLIER));
        }
    }

    @Test
    void doesNotRepeatWithinTheSameMillisecond() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            ids.add(NoticeIds.next(EARLIER));
        }

        assertThat(ids).hasSize(10_000);
    }
}
