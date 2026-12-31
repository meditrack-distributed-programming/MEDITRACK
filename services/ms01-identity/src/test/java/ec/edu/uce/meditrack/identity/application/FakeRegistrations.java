package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.EmailVerification;
import ec.edu.uce.meditrack.identity.domain.OutboxEvent;
import ec.edu.uce.meditrack.identity.domain.PendingPatient;
import ec.edu.uce.meditrack.identity.ports.out.RegistrationRepositoryPort;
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

/** Registrations kept in memory, with the events that the real store would write. */
class FakeRegistrations implements RegistrationRepositoryPort {

    final Set<String> usernames = new HashSet<>();
    final Map<String, PendingPatient> byHash = new HashMap<>();
    final Map<UUID, Instant> verified = new HashMap<>();
    final Set<UUID> active = new HashSet<>();
    final List<OutboxEvent> events = new ArrayList<>();
    boolean failOnSave;

    @Override
    public boolean usernameExists(String username) {
        return usernames.contains(username);
    }

    @Override
    public void savePending(PendingPatient patient, OutboxEvent registered) {
        if (failOnSave) {
            throw new AccountStoreUnavailableException(new IllegalStateException("database down"));
        }
        usernames.add(patient.username());
        byHash.put(patient.tokenHash(), patient);
        events.add(registered);
    }

    @Override
    public void saveForCleanup(PendingPatient patient) {
        if (failOnSave) {
            throw new AccountStoreUnavailableException(new IllegalStateException("database down"));
        }
        usernames.add(patient.username());
        byHash.put(patient.tokenHash(), patient);
    }

    @Override
    public Optional<EmailVerification> findVerification(String tokenHash) {
        return Optional.ofNullable(byHash.get(tokenHash)).map(patient -> new EmailVerification(
                patient.accountId(), patient.username(), patient.email(), patient.expiresAt(),
                verified.get(patient.accountId())));
    }

    @Override
    public boolean activate(UUID accountId, Instant verifiedAt, OutboxEvent activated) {
        if (verified.containsKey(accountId)) {
            return false;
        }
        verified.put(accountId, verifiedAt);
        active.add(accountId);
        events.add(activated);
        return true;
    }

    @Override
    public List<PendingPatient> findExpiredUnverified(Instant now, int limit) {
        return byHash.values().stream()
                .filter(patient -> !verified.containsKey(patient.accountId()))
                .filter(patient -> patient.expiresAt().isBefore(now))
                .sorted(Comparator.comparing(PendingPatient::expiresAt))
                .limit(limit)
                .toList();
    }

    @Override
    public void deleteUnverified(UUID accountId) {
        if (verified.containsKey(accountId)) {
            return;
        }
        byHash.values().stream()
                .filter(patient -> patient.accountId().equals(accountId))
                .findFirst()
                .ifPresent(patient -> {
                    byHash.remove(patient.tokenHash());
                    usernames.remove(patient.username());
                });
    }
}
