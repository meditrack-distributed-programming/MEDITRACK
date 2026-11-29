package ec.edu.uce.meditrack.identity.ports.in;

import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.AccountStoreUnavailableException;
import ec.edu.uce.meditrack.identity.domain.Credentials;
import ec.edu.uce.meditrack.identity.domain.DirectoryUnavailableException;
import ec.edu.uce.meditrack.identity.domain.InvalidCredentialsException;

/** Signs in a person and gives them an access token. */
public interface SignInUseCase {

    /**
     * @return the access token of the account
     * @throws InvalidCredentialsException if the directory refuses the credentials or the account may
     *     not use MediTrack
     * @throws DirectoryUnavailableException if the directory cannot answer
     * @throws AccountStoreUnavailableException if the accounts cannot be read
     */
    AccessToken signIn(Credentials credentials);
}
