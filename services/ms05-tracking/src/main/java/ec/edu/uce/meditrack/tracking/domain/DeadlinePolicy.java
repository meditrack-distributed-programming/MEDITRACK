package ec.edu.uce.meditrack.tracking.domain;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * How long a referral may wait in each stage before someone must be warned. Only two stages wait for
 * the destination facility: {@link Stage#SUBMITTED} (to confirm the receipt) and
 * {@link Stage#RECEIVED} (to accept or return it). The default of both is 72 hours, from the IESS
 * manual GCA-P03 (an answer within 72 working hours, otherwise it counts as negative); calendar
 * hours are used, not working hours, to keep the rule simple. QA and the tests use a few minutes.
 *
 * @param submitted the limit to confirm the receipt
 * @param received the limit to accept or return it once received
 */
public record DeadlinePolicy(Duration submitted, Duration received) {

    public DeadlinePolicy {
        requirePositive(submitted, "submitted");
        requirePositive(received, "received");
    }

    /** The stages that wait for the destination, in the order they happen. */
    public List<Stage> waitingStages() {
        return List.of(Stage.SUBMITTED, Stage.RECEIVED);
    }

    /** The limit of a stage that waits. */
    public Duration limitOf(Stage stage) {
        return switch (stage) {
            case SUBMITTED -> submitted;
            case RECEIVED -> received;
            default -> throw new IllegalArgumentException(stage + " does not wait for the destination");
        };
    }

    private static void requirePositive(Duration limit, String name) {
        Objects.requireNonNull(limit, name);
        if (limit.isNegative() || limit.isZero()) {
            throw new IllegalArgumentException(name + " must be longer than zero");
        }
    }
}
