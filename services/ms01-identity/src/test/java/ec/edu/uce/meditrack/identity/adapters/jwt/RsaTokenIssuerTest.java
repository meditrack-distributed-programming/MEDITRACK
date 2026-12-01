package ec.edu.uce.meditrack.identity.adapters.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Role;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class RsaTokenIssuerTest {

    private static final TokenProperties PROPERTIES = properties(null, true);
    private static final RSAKey KEY = SigningKeys.load(PROPERTIES);

    @Test
    void signsTheClaimsOfAnAccountWithRs256() throws JOSEException {
        Account physician = account("center-a", null, Role.ORIGINATING_PHYSICIAN);

        Jwt token = decode(issue(physician));

        assertThat(token.getHeaders())
                .containsEntry("alg", "RS256")
                .containsEntry("kid", KEY.getKeyID());
        assertThat(token.getClaimAsString("iss")).isEqualTo("meditrack-ms01");
        assertThat(token.getAudience()).containsExactly("meditrack-api");
        assertThat(token.getSubject()).isEqualTo(physician.id().toString());
        assertThat(token.getClaimAsStringList("roles"))
                .containsExactly("ORIGINATING_PHYSICIAN");
        assertThat(token.getClaimAsString("facility_id")).isEqualTo("center-a");
        assertThat(token.getClaims()).doesNotContainKey("patient_id");
        assertThat(token.getId()).isNotBlank();
    }

    @Test
    void expiresAfterFifteenMinutes() throws JOSEException {
        Jwt token = decode(issue(account("center-a", null, Role.SUPERVISOR)));

        assertThat(Duration.between(token.getIssuedAt(), token.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void namesThePatientOnlyForAnAccountWithThePatientRole() throws JOSEException {
        Jwt patient = decode(issue(account(null, "PAT-SYN-0001", Role.PATIENT)));
        Jwt other = decode(issue(account("center-a", "PAT-SYN-0001", Role.ADMIN)));

        assertThat(patient.getClaimAsString("patient_id")).isEqualTo("PAT-SYN-0001");
        assertThat(patient.getClaims()).doesNotContainKey("facility_id");
        assertThat(other.getClaims()).doesNotContainKey("patient_id");
    }

    @Test
    void givesEveryTokenItsOwnIdentifier() throws JOSEException {
        Account account = account("center-a", null, Role.ADMIN);

        assertThat(decode(issue(account)).getId()).isNotEqualTo(decode(issue(account)).getId());
    }

    @Test
    void isRejectedAfterItExpires() {
        Clock twentyMinutesAgo = Clock.fixed(
                Instant.now().minus(Duration.ofMinutes(20)), ZoneOffset.UTC);
        AccessToken old = new RsaTokenIssuer(KEY, PROPERTIES, twentyMinutesAgo)
                .issue(account("center-a", null, Role.ADMIN));

        assertThatThrownBy(() -> decode(old))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void isRejectedByAVerifierWithAnotherKey() throws JOSEException {
        RSAPublicKey otherKey = SigningKeys.load(PROPERTIES).toRSAPublicKey();
        AccessToken token = issue(account("center-a", null, Role.ADMIN));

        assertThatThrownBy(() -> NimbusJwtDecoder.withPublicKey(otherKey)
                        .build()
                        .decode(token.value()))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void usesTheKeyGivenInPemFormat() throws Exception {
        KeyPair pair = newKeyPair(2048);
        String pem = pem(pair);

        RSAKey loaded = SigningKeys.load(properties(pem, false));
        RSAKey fromOneLine = SigningKeys.load(properties(pem.replace("\n", "\\n"), false));

        assertThat(loaded.toRSAPublicKey()).isEqualTo(pair.getPublic());
        assertThat(fromOneLine.getKeyID()).isEqualTo(loaded.getKeyID());
    }

    @Test
    void doesNotStartWithoutAKey() {
        assertThatThrownBy(() -> SigningKeys.load(properties(" ", false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No signing key");
    }

    @Test
    void rejectsAShortKey() throws NoSuchAlgorithmException {
        String pem = pem(newKeyPair(1024));

        assertThatThrownBy(() -> SigningKeys.load(properties(pem, false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("2048");
    }

    @Test
    void rejectsATextThatIsNotAKeyWithoutRepeatingIt() {
        assertThatThrownBy(() -> SigningKeys.load(properties("not-a-key-value", false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("not-a-key-value")
                .hasNoCause();
    }

    @Test
    void carriesTheNameOfThePersonOnlyWhenTheDirectoryHasOne() throws JOSEException {
        Account account = account("center-a", null, Role.ADMIN);
        RsaTokenIssuer issuer = new RsaTokenIssuer(KEY, PROPERTIES, Clock.systemUTC());

        assertThat(decode(issuer.issue(account, "Carlos Andrade")).getClaimAsString("name"))
                .isEqualTo("Carlos Andrade");
        assertThat(decode(issuer.issue(account)).hasClaim("name")).isFalse();
    }

    private static AccessToken issue(Account account) {
        return new RsaTokenIssuer(KEY, PROPERTIES, Clock.systemUTC()).issue(account);
    }

    private static Jwt decode(AccessToken token) throws JOSEException {
        return NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build().decode(token.value());
    }

    private static Account account(String facility, String patient, Role role) {
        return new Account(UUID.randomUUID(), "someone", UUID.randomUUID(), true, Set.of(role),
                facility, patient);
    }

    private static TokenProperties properties(String privateKey, boolean ephemeralKeyAllowed) {
        return new TokenProperties("meditrack-ms01", "meditrack-api", Duration.ofMinutes(15),
                privateKey, null, ephemeralKeyAllowed);
    }

    private static KeyPair newKeyPair(int bits) throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits);
        return generator.generateKeyPair();
    }

    private static String pem(KeyPair pair) {
        // Built here, so that no key is ever written in the source code
        String label = "PRIVATE KEY";
        return "-----BEGIN " + label + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes())
                        .encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END " + label + "-----\n";
    }
}
