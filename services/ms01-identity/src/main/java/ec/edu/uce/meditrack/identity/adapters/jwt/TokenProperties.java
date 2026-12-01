package ec.edu.uce.meditrack.identity.adapters.jwt;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the access tokens.
 *
 * @param issuer value of the {@code iss} claim
 * @param audience value of the {@code aud} claim
 * @param lifetime time during which a token is valid
 * @param privateKey RSA private key in PEM format (PKCS#8), taken from a secret
 * @param previousPublicKey public key that signed tokens before the last rotation, in PEM format;
 *     published until those tokens expire, then removed
 * @param ephemeralKeyAllowed whether a temporary key may be generated when no key is configured; only
 *     for local development and tests
 */
@ConfigurationProperties("meditrack.token")
record TokenProperties(
        @DefaultValue("meditrack-ms01") String issuer,
        @DefaultValue("meditrack-api") String audience,
        @DefaultValue("15m") Duration lifetime,
        String privateKey,
        String previousPublicKey,
        @DefaultValue("false") boolean ephemeralKeyAllowed) {

    /** The private key never appears in the text form. */
    @Override
    public String toString() {
        return "TokenProperties[issuer=" + issuer + ", audience=" + audience + ", lifetime="
                + lifetime + ", privateKey=***, previousPublicKey="
                + (previousPublicKey == null || previousPublicKey.isBlank() ? "none" : "set")
                + ", ephemeralKeyAllowed=" + ephemeralKeyAllowed + "]";
    }
}
