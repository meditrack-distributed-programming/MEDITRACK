package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Signs access tokens with RS256: only MS-01 can create them and anyone can verify them. */
class RsaTokenIssuer implements TokenIssuerPort {

    private final JwtEncoder encoder;
    private final String keyId;
    private final TokenProperties properties;
    private final Clock clock;

    RsaTokenIssuer(RSAKey signingKey, TokenProperties properties, Clock clock) {
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
        this.keyId = signingKey.getKeyID();
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public AccessToken issue(Account account) {
        Instant now = clock.instant();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(account.id().toString())
                .claim("roles", account.roles().stream().map(Enum::name).sorted().toList())
                .issuedAt(now)
                .expiresAt(now.plus(properties.lifetime()))
                .id(UUID.randomUUID().toString());
        if (account.facilityId() != null) {
            claims.claim("facility_id", account.facilityId());
        }
        account.linkedPatient().ifPresent(patient -> claims.claim("patient_id", patient));

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyId).type("JWT").build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims.build()))
                .getTokenValue();
        return new AccessToken(value, properties.lifetime());
    }
}
