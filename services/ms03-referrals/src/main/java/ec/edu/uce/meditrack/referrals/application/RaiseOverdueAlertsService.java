package ec.edu.uce.meditrack.referrals.application;

import ec.edu.uce.meditrack.referrals.ports.in.RaiseOverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlert;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueAlerts;
import ec.edu.uce.meditrack.referrals.ports.out.OverdueEventOutbox;
import ec.edu.uce.meditrack.referrals.ports.out.ReceiptOverdueEvent;
import ec.edu.uce.meditrack.referrals.ports.out.UnitOfWork;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Raises the alert of every referral that waited longer than the window without being received. The
 * alerts and their events are written in one transaction, so an alert exists if and only if its
 * event is in the outbox, and running it again raises nothing twice.
 */
public final class RaiseOverdueAlertsService implements RaiseOverdueAlerts {

    private final OverdueAlerts alerts;
    private final OverdueEventOutbox outbox;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Duration window;
    private final Supplier<UUID> ids;

    public RaiseOverdueAlertsService(
            OverdueAlerts alerts,
            OverdueEventOutbox outbox,
            UnitOfWork unitOfWork,
            Clock clock,
            Duration window,
            Supplier<UUID> ids) {
        this.alerts = alerts;
        this.outbox = outbox;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
        this.window = window;
        this.ids = ids;
    }

    @Override
    public int raiseDue() {
        Instant now = clock.instant();
        return unitOfWork.run(() -> {
            List<OverdueAlert> raised = alerts.raiseDue(now, window);
            for (OverdueAlert alert : raised) {
                outbox.append(new ReceiptOverdueEvent(ids.get(), alert, now));
            }
            return raised.size();
        });
    }
}
