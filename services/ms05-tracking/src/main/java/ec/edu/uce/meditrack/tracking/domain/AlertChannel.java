package ec.edu.uce.meditrack.tracking.domain;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The live channel of the deadline alerts of one facility: an MQTT topic that only the receiving
 * coordinators of that facility may read. The topic names the facility and nothing else, so it
 * carries no patient data.
 *
 * @param facilityId the facility that has to act on the alerts
 */
public record AlertChannel(String facilityId) {

    /** Every channel starts with this; the facility id is its last level. */
    public static final String PREFIX = "meditrack/deadlines/escalations/";

    /** The facility ids of MS-02: lowercase letters and digits in groups joined by hyphens. */
    private static final Pattern FACILITY_ID = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    public AlertChannel {
        Objects.requireNonNull(facilityId, "facilityId");
    }

    /** The channel of a facility, or empty if the text is not a facility id (for example a wildcard). */
    public static Optional<AlertChannel> ofFacility(String facilityId) {
        return facilityId != null && FACILITY_ID.matcher(facilityId).matches()
                ? Optional.of(new AlertChannel(facilityId))
                : Optional.empty();
    }

    /** The channel that a topic names exactly, or empty for any other topic or a topic with wildcards. */
    public static Optional<AlertChannel> ofTopic(String topic) {
        return topic != null && topic.startsWith(PREFIX)
                ? ofFacility(topic.substring(PREFIX.length()))
                : Optional.empty();
    }

    /** The MQTT topic, for example {@code meditrack/deadlines/escalations/hosp-b}. */
    public String topic() {
        return PREFIX + facilityId;
    }
}
