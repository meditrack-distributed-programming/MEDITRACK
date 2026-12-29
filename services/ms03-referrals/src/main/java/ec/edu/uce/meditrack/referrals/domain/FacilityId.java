package ec.edu.uce.meditrack.referrals.domain;

import java.util.regex.Pattern;

/**
 * Code of a facility, the same value as in MS-02 and in the {@code facility_id} claim of the
 * token.
 */
public record FacilityId(String value) {

    private static final Pattern FORMAT = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    public FacilityId {
        if (value == null || value.length() < 3 || value.length() > 40
                || !FORMAT.matcher(value).matches()) {
            throw new InvalidReferralException(
                    "A facility id has 3 to 40 lowercase letters, digits and hyphens");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
