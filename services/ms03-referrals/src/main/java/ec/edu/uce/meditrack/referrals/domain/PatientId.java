package ec.edu.uce.meditrack.referrals.domain;

import java.util.regex.Pattern;

/** Synthetic code of a patient, such as PAT-SYN-0001. No other patient data lives here. */
public record PatientId(String value) {

    private static final Pattern FORMAT = Pattern.compile("PAT-[A-Z]{3}-[0-9]{4}");

    public PatientId {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidReferralException("A patient id looks like PAT-SYN-0001");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
