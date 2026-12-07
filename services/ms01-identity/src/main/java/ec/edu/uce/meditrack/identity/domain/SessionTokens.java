package ec.edu.uce.meditrack.identity.domain;

/**
 * A new access token and the refresh token that replaces the one just used. Both are credentials, so
 * the text form hides them.
 */
public record SessionTokens(AccessToken accessToken, String refreshToken, String username) {

    @Override
    public String toString() {
        return "SessionTokens[accessToken=***, refreshToken=***, username=" + username + "]";
    }
}
