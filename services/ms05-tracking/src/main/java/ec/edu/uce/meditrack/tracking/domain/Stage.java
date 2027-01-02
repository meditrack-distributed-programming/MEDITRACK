package ec.edu.uce.meditrack.tracking.domain;

/**
 * The stage of a referral, the same as its status in MS-03. Inside one version a referral only moves
 * forward: submitted, received, then accepted or returned, then closed. A return ends the version;
 * the resubmission starts the next one at {@link #SUBMITTED}.
 */
public enum Stage {
    SUBMITTED(1),
    RECEIVED(2),
    ACCEPTED(3),
    RETURNED(3),
    CLOSED(4);

    private final int step;

    Stage(int step) {
        this.step = step;
    }

    /** True if this stage comes after the other one inside the same version. */
    boolean comesAfter(Stage other) {
        return step > other.step;
    }
}
