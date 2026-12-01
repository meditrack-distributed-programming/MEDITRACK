package ec.edu.uce.meditrack.notifications.model;

/**
 * What is remembered about an idempotency key: the notice it created and a fingerprint of the
 * request, to tell a true repetition from a different request that reuses the key.
 *
 * @param noticeId identifier of the notice created with the key
 * @param fingerprint SHA-256 of the content of the request, in hexadecimal
 */
public record IdempotencyGuard(String noticeId, String fingerprint) {}
