package ec.edu.uce.meditrack.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryAccount;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.domain.Role;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SignInServiceTest {

    private static final UUID DIRECTORY_ID = UUID.randomUUID();
    private static final Credentials CREDENTIALS = new Credentials("physician01", "a password");

    private final FakeAccounts accounts = new FakeAccounts();
    private final List<Account> tokensIssuedFor = new ArrayList<>();
    private DirectoryPort directory =
            credentials -> new DirectoryAccount(DIRECTORY_ID, credentials.username());

    @Test
    void issuesATokenAndLinksTheAccountAtTheFirstSignIn() {
        Account account = accounts.add("physician01", null, true, Role.ORIGINATING_PHYSICIAN);

        AccessToken token = signIn(CREDENTIALS);

        assertThat(token.value()).isEqualTo("signed token");
        assertThat(tokensIssuedFor).extracting(Account::id).containsExactly(account.id());
        assertThat(accounts.get(account.id()).directoryId()).isEqualTo(DIRECTORY_ID);
    }

    @Test
    void findsALinkedAccountByItsIdentifierEvenAfterARename() {
        Account account = accounts.add("oldname", DIRECTORY_ID, true, Role.SUPERVISOR);

        signIn(CREDENTIALS);

        assertThat(tokensIssuedFor).extracting(Account::id).containsExactly(account.id());
    }

    @Test
    void ignoresTheCaseOfTheUserName() {
        accounts.add("physician01", null, true, Role.ORIGINATING_PHYSICIAN);

        signIn(new Credentials("Physician01", "a password"));

        assertThat(tokensIssuedFor).hasSize(1);
    }

    @Test
    void refusesADirectoryUserWithoutAccount() {
        assertRefused();
    }

    @Test
    void refusesAnAccountWithoutRolesAndDoesNotLinkIt() {
        Account account = accounts.add("physician01", null, true);

        assertRefused();
        assertThat(accounts.get(account.id()).directoryId()).isNull();
    }

    @Test
    void refusesADisabledAccount() {
        accounts.add("physician01", DIRECTORY_ID, false, Role.ORIGINATING_PHYSICIAN);

        assertRefused();
    }

    @Test
    void refusesANewDirectoryAccountThatReusesTheNameOfALinkedOne() {
        accounts.add("physician01", UUID.randomUUID(), true, Role.ADMIN);

        assertRefused();
    }

    @Test
    void succeedsWhenAnotherRequestLinkedTheAccountFirst() {
        accounts.add("physician01", null, true, Role.ORIGINATING_PHYSICIAN);
        accounts.linkedByAnotherRequest = true;

        signIn(CREDENTIALS);

        assertThat(tokensIssuedFor).hasSize(1);
    }

    @Test
    void doesNotReadAccountsWhenTheDirectoryRefuses() {
        directory = credentials -> {
            throw new InvalidCredentialsException();
        };

        assertRefused();
        assertThat(accounts.reads).isZero();
    }

    @Test
    void reportsADirectoryOutageAsSuch() {
        directory = credentials -> {
            throw new DirectoryUnavailableException(new IllegalStateException("down"));
        };

        assertThatThrownBy(() -> signIn(CREDENTIALS))
                .isInstanceOf(DirectoryUnavailableException.class);
        assertThat(tokensIssuedFor).isEmpty();
    }

    private void assertRefused() {
        assertThatThrownBy(() -> signIn(CREDENTIALS))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThat(tokensIssuedFor).isEmpty();
    }

    private AccessToken signIn(Credentials credentials) {
        return new SignInService(directory, accounts, (account, name) -> {
                    tokensIssuedFor.add(account);
                    return new AccessToken("signed token", Duration.ofMinutes(15));
                })
                .signIn(credentials);
    }

    private static final class FakeAccounts implements AccountRepositoryPort {

        private final Map<UUID, Account> stored = new LinkedHashMap<>();
        private boolean linkedByAnotherRequest;
        private int reads;

        Account add(String username, UUID directoryId, boolean active, Role... roles) {
            Account account = new Account(UUID.randomUUID(), username, directoryId, active,
                    Set.of(roles), "center-a", null);
            stored.put(account.id(), account);
            return account;
        }

        Account get(UUID id) {
            return stored.get(id);
        }

        @Override
        public Optional<Account> findByDirectoryId(UUID directoryId) {
            reads++;
            return stored.values().stream()
                    .filter(account -> directoryId.equals(account.directoryId()))
                    .findFirst();
        }

        @Override
        public Optional<Account> findByUsername(String username) {
            reads++;
            return stored.values().stream()
                    .filter(account -> account.username().equals(username))
                    .findFirst();
        }

        @Override
        public boolean bindDirectoryId(UUID accountId, UUID directoryId) {
            Account account = stored.get(accountId);
            stored.put(accountId, new Account(account.id(), account.username(), directoryId,
                    account.active(), account.roles(), account.facilityId(), account.patientId()));
            return !linkedByAnotherRequest;
        }
    }
}
