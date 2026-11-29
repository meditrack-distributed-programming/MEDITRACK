package ec.edu.uce.meditrack.identity.domain;

import java.time.Duration;
import java.util.Objects;

/**
 * Signed token that proves who the bearer is. It is a credential, so its text form hides it.
 *
 * @param value compact form of the signed token
 * @param lifetime time during which the token is valid, counted from its creation
 */
public record AccessToken(String value, Duration lifetime) {

    public AccessToken {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(lifetime, "lifetime");
    }

    @Override
    public String toString() {
        return "AccessToken[value=***, lifetime=" + lifetime + "]";
    }
}
