package ec.edu.uce.meditrack.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticeNotFoundException;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.repository.NoticeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Rules of the inbox, without a database. */
class NoticeServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00.123456Z");
    private static final Instant NOW_IN_MILLIS = Instant.parse("2026-11-29T15:00:00.123Z");

    private final NoticeRepository repository = mock(NoticeRepository.class);
    private final NoticeService service =
            new NoticeService(repository, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void listsTheInboxOfTheCaller() {
        NoticePage page = new NoticePage(List.of(), null);
        when(repository.findByRecipient("ana", 20, null)).thenReturn(page);

        assertThat(service.list("ana", 20, null)).isSameAs(page);
    }

    @Test
    void marksTheNoticeWithTheCurrentTimeInMilliseconds() {
        Notice read = new Notice("id", "ana", "WELCOME", "t", "m", NOW, NOW_IN_MILLIS);
        when(repository.markAsRead("ana", "id", NOW_IN_MILLIS)).thenReturn(Optional.of(read));

        assertThat(service.markAsRead("ana", "id")).isEqualTo(read);
    }

    @Test
    void reportsANoticeThatTheCallerDoesNotHave() {
        when(repository.markAsRead("ana", "id", NOW_IN_MILLIS)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markAsRead("ana", "id"))
                .isInstanceOf(NoticeNotFoundException.class);
    }
}
