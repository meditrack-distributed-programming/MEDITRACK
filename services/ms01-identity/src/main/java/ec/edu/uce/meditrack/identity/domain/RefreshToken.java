package ec.edu.uce.meditrack.identity.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Stored form of a refresh token. Only the hash is kept, never the token itself.
 *
 * @param hash SHA-256 of the token, in hexadecimal
 * @param familyId session the token belongs to; every refresh keeps it
 * @param username account of the session
 * @param expiresAt end of this token
 * @param sessionEndsAt end of the whole session
 * @param used whether the token was already exchanged or the session was closed
 */
public record RefreshToken(
        String hash,
        UUID familyId,
        String username,
        Instant expiresAt,
        Instant sessionEndsAt,
        boolean used) {}
