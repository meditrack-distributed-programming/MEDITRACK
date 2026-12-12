package ec.edu.uce.meditrack.referrals.ports.out;

import java.util.function.Supplier;

/**
 * A group of changes that succeed or fail together. The use cases do not know what a transaction
 * is; they only ask for the referral and its event to be written as one.
 */
public interface UnitOfWork {

    /** Runs the work; if it throws, everything it wrote is undone. */
    <T> T run(Supplier<T> work);
}
