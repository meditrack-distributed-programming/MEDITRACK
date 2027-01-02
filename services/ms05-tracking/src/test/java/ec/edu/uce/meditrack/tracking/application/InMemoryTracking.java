package ec.edu.uce.meditrack.tracking.application;

import ec.edu.uce.meditrack.tracking.domain.DeadlineAlert;
import ec.edu.uce.meditrack.tracking.domain.Stage;
import ec.edu.uce.meditrack.tracking.domain.TrackedReferral;
import ec.edu.uce.meditrack.tracking.ports.out.DeadlineAlerts;
import ec.edu.uce.meditrack.tracking.ports.out.ReferralTrackingStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The view and the alerts kept in maps, as the two tables would, for the tests without a database. */
final class InMemoryTracking implements ReferralTrackingStore, DeadlineAlerts {

    final Map<UUID, TrackedReferral> referrals = new HashMap<>();
    final List<DeadlineAlert> alerts = new ArrayList<>();
    final Set<UUID> published = new HashSet<>();
    int saves;

    @Override
    public Optional<TrackedReferral> find(UUID referralId) {
        return Optional.ofNullable(referrals.get(referralId));
    }

    @Override
    public void save(TrackedReferral referral) {
        referrals.put(referral.referralId(), referral);
        saves++;
    }

    @Override
    public List<TrackedReferral> findOverdueWithoutAlert(Stage stage, Instant waitingBefore, int limit) {
        return referrals.values().stream()
                .filter(r -> r.stage() == stage && !r.waitingSince().isAfter(waitingBefore))
                .filter(r -> alerts.stream().noneMatch(a -> a.referralId().equals(r.referralId())
                        && a.version() == r.version() && a.stage() == r.stage()))
                .sorted(Comparator.comparing(TrackedReferral::waitingSince))
                .limit(limit)
                .toList();
    }

    @Override
    public List<TrackedReferral> findWaitingAt(String destinationFacilityId, List<Stage> stages, int limit) {
        return referrals.values().stream()
                .filter(r -> r.destinationFacilityId().equals(destinationFacilityId) && stages.contains(r.stage()))
                .sorted(Comparator.comparing(TrackedReferral::waitingSince))
                .limit(limit)
                .toList();
    }

    @Override
    public boolean add(DeadlineAlert alert) {
        boolean exists = alerts.stream().anyMatch(a -> a.referralId().equals(alert.referralId())
                && a.version() == alert.version() && a.stage() == alert.stage());
        if (exists) {
            return false;
        }
        alerts.add(alert);
        return true;
    }

    @Override
    public List<DeadlineAlert> claimPending(Instant now, Duration lease, int limit) {
        // One thread in the tests: there is no other replica to book against
        return alerts.stream().filter(a -> !published.contains(a.eventId())).limit(limit).toList();
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        published.add(eventId);
    }
}
