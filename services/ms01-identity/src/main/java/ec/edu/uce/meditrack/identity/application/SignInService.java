package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryAccount;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;
import ec.edu.uce.meditrack.identity.ports.in.SignInUseCase;
import ec.edu.uce.meditrack.identity.ports.out.AccountRepositoryPort;
import ec.edu.uce.meditrack.identity.ports.out.DirectoryPort;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.util.Locale;

/**
 * The directory decides who the person is and MediTrack decides what the person may do. A token is
 * issued only when both agree.
 */
public class SignInService implements SignInUseCase {

    private final DirectoryPort directory;
    private final AccountRepositoryPort accounts;
    private final TokenIssuerPort tokens;

    public SignInService(
            DirectoryPort directory, AccountRepositoryPort accounts, TokenIssuerPort tokens) {
        this.directory = directory;
        this.accounts = accounts;
        this.tokens = tokens;
    }

    @Override
    public AccessToken signIn(Credentials credentials) {
        DirectoryAccount person = directory.authenticate(credentials);
        Account account = accounts.findByDirectoryId(person.objectGuid())
                .orElseGet(() -> firstSignIn(person));
        if (!account.maySignIn()) {
            // Same failure as a wrong password: the caller learns nothing about the account
            throw new InvalidCredentialsException();
        }
        return tokens.issue(account, person.name());
    }

    /**
     * Finds the account by user name and links it with the directory identifier. An account already
     * linked to another identifier is refused: a new directory account that reuses the name of an old
     * one must not inherit its permissions.
     */
    private Account firstSignIn(DirectoryAccount person) {
        Account account = accounts.findByUsername(person.username().toLowerCase(Locale.ROOT))
                .filter(found -> found.directoryId() == null)
                .filter(Account::maySignIn)
                .orElseThrow(InvalidCredentialsException::new);
        if (accounts.bindDirectoryId(account.id(), person.objectGuid())) {
            return account;
        }
        // Another request of the same person may have linked it a moment ago
        return accounts.findByDirectoryId(person.objectGuid())
                .orElseThrow(InvalidCredentialsException::new);
    }
}
