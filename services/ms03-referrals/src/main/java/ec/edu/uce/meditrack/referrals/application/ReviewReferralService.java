package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.domain.Actor;
import ec.edu.uce.meditrack.referrals.domain.HistoryEntry;
import ec.edu.uce.meditrack.referrals.domain.Referral;
import ec.edu.uce.meditrack.referrals.domain.ReferralNotFoundException;
import ec.edu.uce.meditrack.referrals.ports.in.AcceptReferral;
import ec.edu.uce.meditrack.referrals.ports.in.CloseReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ReceiveReferral;
import ec.edu.uce.meditrack.referrals.ports.in.ReturnReferral;
import ec.edu.uce.meditrack.referrals.ports.out.EventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEvent;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralEventType;
import ec.edu.uce.meditrack.referrals.ports.out.ReferralRepository;
import ec.edu.uce.meditrack.referrals.ports.out.StoredReferral;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * What happens to a referral after it is sent: the destination confirms that it arrived, accepts it
 * or returns it, and the origin closes it once accepted. The four work the same way, so they share
 * {@link #change}: read the referral, ask it to do the action (it checks who asks and the status),
 * and write the new state and its event together, or not at all.
 *
 * <p>If somebody else changes the referral between the read and the write, the store refuses the
 * write and nothing is stored.
 */
public final class ReviewReferralService implements ReceiveReferral, AcceptReferral, ReturnReferral, CloseReferral {

    private final ReferralRepository referrals;
    private final EventOutbox outbox;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Supplier<UUID> ids;

    public ReviewReferralService(
            ReferralRepository referrals,
            EventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock,
            Supplier<UUID> ids) {
        this.referrals = referrals;
        this.outbox = outbox;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public Referral receive(Actor coordinator, UUID referralId, String correlationId) {
        return change(referralId, coordinator, correlationId, ReferralEventType.RECEIVED,
                (referral, now) -> referral.receive(coordinator, now));
    }

    @Override
    public Referral accept(Actor coordinator, UUID referralId, String correlationId) {
        return change(referralId, coordinator, correlationId, ReferralEventType.ACCEPTED,
                (referral, now) -> referral.accept(coordinator, now));
    }

    @Override
    public Referral returnForCorrection(
            Actor coordinator, UUID referralId, String reason, String correlationId) {
        return change(referralId, coordinator, correlationId, ReferralEventType.RETURNED,
                (referral, now) -> referral.returnForCorrection(coordinator, reason, now));
    }

    @Override
    public Referral close(Actor coordinator, UUID referralId, String correlationId) {
        return change(referralId, coordinator, correlationId, ReferralEventType.CLOSED,
                (referral, now) -> referral.close(coordinator, now));
    }

    private Referral change(
            UUID referralId,
            Actor actor,
            String correlationId,
            ReferralEventType type,
            BiFunction<Referral, Instant, Referral> action) {
        StoredReferral stored = referrals.findById(referralId)
                .orElseThrow(() -> new ReferralNotFoundException(referralId));
        Instant now = clock.instant();
        Referral changed = action.apply(stored.referral(), now);
        ReferralEvent event = new ReferralEvent(
                ids.get(), type, changed, actor, lastReason(changed), now, correlationId);

        return unitOfWork.run(() -> {
            referrals.update(changed, stored.lockVersion());
            outbox.append(event);
            return changed;
        });
    }

    /** The reason of the last history entry: the domain already trimmed it. Null if there is none. */
    private static String lastReason(Referral referral) {
        List<HistoryEntry> history = referral.history();
        return history.get(history.size() - 1).reason();
    }
}
