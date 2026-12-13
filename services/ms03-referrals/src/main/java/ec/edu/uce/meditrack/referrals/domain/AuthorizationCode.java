package ec.edu.uce.meditrack.referrals.domain;

import java.util.regex.Pattern;

/** Authorization that an EXTERNAL referral needs. */
public record AuthorizationCode(String value) {

    private static final Pattern FORMAT = Pattern.compile("[A-Z0-9-]{6,20}");

    public AuthorizationCode {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidReferralException(
                    "An authorization code has 6 to 20 capital letters, digits and hyphens");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
