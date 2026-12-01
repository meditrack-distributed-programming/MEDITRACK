package ec.edu.uce.meditrack.notifications.service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * Identifiers of notices in the UUID version 7 format (RFC 9562): the first 48 bits are the time in
 * milliseconds, so sorting the identifiers sorts the notices by creation time. The rest is random.
 */
final class NoticeIds {

    private static final SecureRandom RANDOM = new SecureRandom();

    private NoticeIds() {}

    static String next(Instant createdAt) {
        long millis = createdAt.toEpochMilli();
        // 48 bits of time, 4 bits of version (7) and 12 random bits
        long high = (millis << 16) | 0x7000L | (RANDOM.nextInt() & 0x0FFFL);
        // 2 bits of variant (10) and 62 random bits
        long low = (RANDOM.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(high, low).toString();
    }
}
