package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Obtains the RSA key that signs the tokens. */
final class SigningKeys {

    private static final Logger log = LoggerFactory.getLogger(SigningKeys.class);
    private static final int MINIMUM_BITS = 2048;

    private SigningKeys() {}

    /**
     * @return the configured key, or a temporary one when that is explicitly allowed
     * @throws IllegalStateException if there is no usable key, so that the service does not start
     */
    static RSAKey load(TokenProperties properties) {
        try {
            RSAPrivateCrtKey privateKey;
            if (properties.privateKey() != null && !properties.privateKey().isBlank()) {
                privateKey = parse(properties.privateKey());
            } else if (properties.ephemeralKeyAllowed()) {
                log.warn("Using a temporary signing key: tokens stop being valid at the next start");
                privateKey = generate();
            } else {
                throw new IllegalStateException("No signing key: set JWT_PRIVATE_KEY, or "
                        + "JWT_EPHEMERAL_KEY=true for local development");
            }
            if (privateKey.getModulus().bitLength() < MINIMUM_BITS) {
                throw new IllegalStateException(
                        "The signing key must have at least " + MINIMUM_BITS + " bits");
            }
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(
                            privateKey.getModulus(), privateKey.getPublicExponent()));
            return new RSAKey.Builder(publicKey)
                    .privateKey(privateKey)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    // Identifies the key, so that verifiers can choose it during a rotation
                    .keyIDFromThumbprint()
                    .build();
        } catch (GeneralSecurityException | JOSEException e) {
            throw new IllegalStateException("The signing key cannot be used", e);
        }
    }

    /**
     * @return the public key used before the last rotation, if one is configured
     * @throws IllegalStateException if the configured value is not an RSA public key
     */
    static Optional<RSAKey> loadPrevious(TokenProperties properties) {
        String pem = properties.previousPublicKey();
        if (pem == null || pem.isBlank()) {
            return Optional.empty();
        }
        try {
            byte[] encoded = Base64.getDecoder().decode(pem
                    .replace("\\n", "\n")
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s", ""));
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(encoded));
            return Optional.of(new RSAKey.Builder(publicKey)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyIDFromThumbprint()
                    .build());
        } catch (IllegalArgumentException | ClassCastException | GeneralSecurityException
                | JOSEException e) {
            throw new IllegalStateException(
                    "The previous public key is not an RSA public key in PEM format");
        }
    }

    private static RSAPrivateCrtKey parse(String pem) {
        String base64 = pem
                // A secret stored in one line carries the line breaks as the two characters \n
                .replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] encoded = Base64.getDecoder().decode(base64);
            return (RSAPrivateCrtKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(encoded));
        } catch (IllegalArgumentException | ClassCastException | GeneralSecurityException e) {
            // The cause is not attached: it must never carry parts of the key into a log
            throw new IllegalStateException(
                    "The signing key is not a PKCS#8 RSA private key in PEM format");
        }
    }

    private static RSAPrivateCrtKey generate() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(MINIMUM_BITS);
        return (RSAPrivateCrtKey) generator.generateKeyPair().getPrivate();
    }
}
