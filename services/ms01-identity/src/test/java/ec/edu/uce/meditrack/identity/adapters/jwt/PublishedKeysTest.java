package ec.edu.uce.meditrack.identity.adapters.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** The set of published keys during normal operation and during a rotation. */
class PublishedKeysTest {

    private final TokenConfiguration configuration = new TokenConfiguration();

    @Test
    void publishesOnlyThePublicHalfOfTheCurrentKey() {
        TokenProperties properties = properties(null);
        RSAKey current = SigningKeys.load(properties);

        JWKSet keys = configuration.publishedKeys(current, properties);

        assertThat(keys.getKeys()).singleElement().satisfies(key -> {
            assertThat(key.getKeyID()).isEqualTo(current.getKeyID());
            assertThat(key.isPrivate()).isFalse();
        });
    }

    @Test
    void publishesThePreviousKeyDuringARotation() throws Exception {
        PublicKey previous = newPublicKey();
        TokenProperties properties = properties(pem(previous));
        RSAKey current = SigningKeys.load(properties);

        JWKSet keys = configuration.publishedKeys(current, properties);

        assertThat(keys.getKeys()).hasSize(2);
        assertThat(keys.getKeys().get(0).getKeyID()).isEqualTo(current.getKeyID());
        assertThat(((RSAKey) keys.getKeys().get(1)).toPublicKey()).isEqualTo(previous);
        assertThat(keys.getKeys().stream().filter(JWK::isPrivate)).isEmpty();
    }

    @Test
    void acceptsAPreviousKeyStoredInOneLine() throws Exception {
        String oneLine = pem(newPublicKey()).replace("\n", "\\n");

        assertThat(SigningKeys.loadPrevious(properties(oneLine))).isPresent();
    }

    @Test
    void doesNotStartWithAnInvalidPreviousKey() {
        assertThatThrownBy(() -> SigningKeys.loadPrevious(properties("not-a-key")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("not-a-key");
    }

    private static TokenProperties properties(String previousPublicKey) {
        return new TokenProperties("meditrack-ms01", "meditrack-api", Duration.ofMinutes(15),
                null, previousPublicKey, true);
    }

    private static PublicKey newPublicKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair().getPublic();
    }

    private static String pem(PublicKey key) {
        return "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(key.getEncoded())
                + "\n-----END PUBLIC KEY-----\n";
    }
}
