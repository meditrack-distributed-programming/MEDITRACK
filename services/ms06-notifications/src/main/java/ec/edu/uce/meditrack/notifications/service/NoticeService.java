package ec.edu.uce.meditrack.notifications.service;

import ec.edu.uce.meditrack.notifications.model.CreatedNotice;
import ec.edu.uce.meditrack.notifications.model.IdempotencyGuard;
import ec.edu.uce.meditrack.notifications.model.IdempotencyKeyConflictException;
import ec.edu.uce.meditrack.notifications.model.NewNotice;
import ec.edu.uce.meditrack.notifications.model.Notice;
import ec.edu.uce.meditrack.notifications.model.NoticeNotFoundException;
import ec.edu.uce.meditrack.notifications.model.NoticePage;
import ec.edu.uce.meditrack.notifications.model.NoticeStoreUnavailableException;
import ec.edu.uce.meditrack.notifications.repository.NoticeRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import org.springframework.stereotype.Service;

/**
 * Rules of the notices: a person sees and changes only their own notices, and an automation creates
 * each notice exactly once, however many times it repeats the request.
 */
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
        return notices.markAsRead(recipientId, noticeId, now())
                .orElseThrow(NoticeNotFoundException::new);
    }

    /**
     * Creates a notice once per idempotency key and recipient. Repeating the same request returns the
     * notice of the first one and writes nothing; reusing the key for different content is refused.
     *
     * @throws IdempotencyKeyConflictException when the key was used for a different request
     */
    public CreatedNotice create(NewNotice request, String idempotencyKey) {
        String fingerprint = fingerprint(request);
        Instant createdAt = now();
        Notice notice = new Notice(NoticeIds.next(createdAt), request.recipientId(),
                request.type(), request.title(), request.message(), createdAt, null);
        if (notices.insertOnce(notice, idempotencyKey, fingerprint)) {
            return new CreatedNotice(notice, false);
        }
        IdempotencyGuard guard = notices.findGuard(request.recipientId(), idempotencyKey)
                // The transaction was cancelled by a concurrent write that did not finish: retryable
                .orElseThrow(() -> new NoticeStoreUnavailableException(
                        new IllegalStateException("Concurrent request with the same key")));
        if (!guard.fingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyConflictException();
        }
        Notice original = notices.findById(request.recipientId(), guard.noticeId())
                .orElseThrow(() -> new IllegalStateException("Guard without its notice"));
        return new CreatedNotice(original, true);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /** SHA-256 of the content; each field is preceded by its length so fields cannot shift. */
    static String fingerprint(NewNotice request) {
        StringBuilder content = new StringBuilder();
        for (String field : new String[] {
                request.recipientId(), request.type(), request.title(), request.message()}) {
            content.append(field.length()).append(':').append(field);
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(content.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            // Every Java runtime must provide SHA-256
            throw new IllegalStateException(impossible);
        }
    }
}
