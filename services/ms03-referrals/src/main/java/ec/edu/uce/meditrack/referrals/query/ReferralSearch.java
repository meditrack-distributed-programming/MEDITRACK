package ec.edu.uce.meditrack.referrals.query;

import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.domain.InvalidReferralException;
import ec.edu.uce.meditrack.referrals.domain.ReferralStatus;
import java.time.Instant;

/**
 * What a person asks for. Every value is checked here, so the adapters receive a request that is safe
 * to run.
 *
 * @param text plain text to look for, at most 100 characters; null when there is none
 * @param status keep only this status; null for any
 * @param facilityId keep only referrals whose origin or destination is this facility; null for any
 * @param from keep only referrals changed at or after this moment; null for no lower limit
 * @param to keep only referrals changed before this moment; null for no upper limit
 * @param page starting at 0
 * @param size from 1 to 100
 */
public record ReferralSearch(
        String text,
        ReferralStatus status,
        FacilityId facilityId,
        Instant from,
        Instant to,
        int page,
        int size) {

    public static final int MAX_TEXT = 100;
    public static final int MAX_SIZE = 100;
    /** The search engine does not go deeper than this many results; a longer list needs a filter. */
    public static final int MAX_WINDOW = 10_000;

    public ReferralSearch {
        if (text != null && text.isBlank()) {
            text = null;
        }
        if (text != null && text.length() > MAX_TEXT) {
            throw new InvalidReferralException("The text to look for has at most " + MAX_TEXT + " characters");
        }
        if (page < 0) {
            throw new InvalidReferralException("The page starts at 0");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new InvalidReferralException("The size is from 1 to " + MAX_SIZE);
        }
        if ((long) (page + 1) * size > MAX_WINDOW) {
            throw new InvalidReferralException(
                    "Only the first " + MAX_WINDOW + " referrals can be paged; narrow the search");
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidReferralException("'from' must be before 'to'");
        }
    }

    /** The list of the person is a search with no text and no filter but the status. */
    public static ReferralSearch listing(ReferralStatus status, int page, int size) {
        return new ReferralSearch(null, status, null, null, null, page, size);
    }
}
