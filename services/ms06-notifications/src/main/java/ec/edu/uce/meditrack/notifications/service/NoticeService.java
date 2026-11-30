package ec.edu.uce.meditrack.notifications.service;

import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticeNotFoundException;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.repository.NoticeRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;

/** Rules of the inbox: a person sees and changes only their own notices. */
@Service
public class NoticeService {

    private final NoticeRepository notices;
    private final Clock clock;

    NoticeService(NoticeRepository notices, Clock clock) {
        this.notices = notices;
        this.clock = clock;
    }

    public NoticePage list(String recipientId, int limit, String afterId) {
        return notices.findByRecipient(recipientId, limit, afterId);
    }

    /** Marks a notice of the caller as read; doing it again keeps the first date. */
    public Notice markAsRead(String recipientId, String noticeId) {
        return notices.markAsRead(
                        recipientId, noticeId, clock.instant().truncatedTo(ChronoUnit.MILLIS))
                .orElseThrow(NoticeNotFoundException::new);
    }
}
