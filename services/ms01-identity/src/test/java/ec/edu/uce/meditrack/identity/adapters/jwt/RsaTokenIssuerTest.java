package ec.edu.uce.meditrack.identity.adapters.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Role;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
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
    void isRejectedByAVerifierWithAnotherKey() throws JOSEException {
        RSAPublicKey otherKey = SigningKeys.load(PROPERTIES).toRSAPublicKey();
        AccessToken token = issue(account("center-a", null, Role.ADMIN));

        assertThatThrownBy(() -> NimbusJwtDecoder.withPublicKey(otherKey)
                        .build()
                        .decode(token.value()))
                .isInstanceOf(JwtException.class);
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
}
