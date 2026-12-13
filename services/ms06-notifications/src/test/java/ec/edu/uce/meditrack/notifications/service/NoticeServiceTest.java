package ec.edu.uce.meditrack.notifications.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ec.edu.uce.meditrack.notifications.model.CreatedNotice;
import ec.edu.uce.meditrack.notifications.model.IdempotencyGuard;
import ec.edu.uce.meditrack.notifications.model.IdempotencyKeyConflictException;
import ec.edu.uce.meditrack.notifications.model.NewNotice;
import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.repository.NoticeRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Rules of the inbox and of the creation of notices, without a database. */
class NoticeServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T15:00:00.123456Z");
    private static final Instant NOW_IN_MILLIS = Instant.parse("2026-11-29T15:00:00.123Z");

    private static final NewNotice WELCOME =
            new NewNotice("ana", "WELCOME", "Welcome", "Your account is active");
    private static final String KEY = "welcome:ana";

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
    void createsANewNoticeWithATimeOrderedIdentifier() {
        when(repository.insertOnce(any(Notice.class), eq(KEY), anyString())).thenReturn(true);

        CreatedNotice result = service.create(WELCOME, KEY);

        assertThat(result.replayed()).isFalse();
        assertThat(result.notice().recipientId()).isEqualTo("ana");
        assertThat(result.notice().createdAt()).isEqualTo(NOW_IN_MILLIS);
        assertThat(result.notice().readAt()).isNull();
        // Version 7: the identifier starts with the creation time
        assertThat(result.notice().id()).matches("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab].*");
        verify(repository).insertOnce(result.notice(), KEY, NoticeService.fingerprint(WELCOME));
    }

    @Test
    void returnsTheFirstNoticeWhenTheSameRequestIsRepeated() {
        Notice first = new Notice("first", "ana", "WELCOME", "Welcome", "Your account is active",
                NOW, null);
        when(repository.insertOnce(any(Notice.class), eq(KEY), anyString())).thenReturn(false);
        when(repository.findGuard("ana", KEY)).thenReturn(Optional.of(
                new IdempotencyGuard("first", NoticeService.fingerprint(WELCOME))));
        when(repository.findById("ana", "first")).thenReturn(Optional.of(first));

        CreatedNotice result = service.create(WELCOME, KEY);

        assertThat(result.replayed()).isTrue();
        assertThat(result.notice()).isEqualTo(first);
    }

    @Test
    void refusesTheSameKeyWithADifferentContent() {
        when(repository.insertOnce(any(Notice.class), eq(KEY), anyString())).thenReturn(false);
        when(repository.findGuard("ana", KEY)).thenReturn(Optional.of(
                new IdempotencyGuard("first", NoticeService.fingerprint(WELCOME))));

        NewNotice changed = new NewNotice("ana", "WELCOME", "Welcome", "Another text");
        assertThatThrownBy(() -> service.create(changed, KEY))
                .isInstanceOf(IdempotencyKeyConflictException.class);
    }
}
