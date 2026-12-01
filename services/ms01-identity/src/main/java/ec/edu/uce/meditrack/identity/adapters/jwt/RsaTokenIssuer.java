package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import ec.edu.uce.meditrack.identity.domain.AccessToken;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.ports.out.ServiceTokenIssuerPort;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Signs access tokens with RS256: only MS-01 can create them and anyone can verify them. */
class RsaTokenIssuer implements TokenIssuerPort, ServiceTokenIssuerPort {

    // Short on purpose: an automation asks for a new token when it needs one
    static final Duration SERVICE_TOKEN_LIFETIME = Duration.ofMinutes(5);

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
    public AccessToken issue(Account account, String name) {
        JwtClaimsSet.Builder claims = claims(properties.lifetime())
                .subject(account.id().toString())
                .claim("roles", account.roles().stream().map(Enum::name).sorted().toList());
        if (account.facilityId() != null) {
            claims.claim("facility_id", account.facilityId());
        }
        account.linkedPatient().ifPresent(patient -> claims.claim("patient_id", patient));
        if (name != null && !name.isBlank()) {
            // Standard claim of OpenID Connect, shown by the clients next to the user name
            claims.claim("name", name);
        }
        return sign(claims.build(), properties.lifetime());
    }

    /** A service token has a scope and no roles, so it cannot be used as a person. */
    @Override
    public AccessToken issueService(String clientId, Set<String> scopes) {
        JwtClaimsSet claims = claims(SERVICE_TOKEN_LIFETIME)
                .subject("service:" + clientId)
                .claim("scope", String.join(" ", new TreeSet<>(scopes)))
                .build();
        return sign(claims, SERVICE_TOKEN_LIFETIME);
    }

    private JwtClaimsSet.Builder claims(Duration lifetime) {
        Instant now = clock.instant();
        return JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .issuedAt(now)
                .expiresAt(now.plus(lifetime))
                .id(UUID.randomUUID().toString());
    }

    private AccessToken sign(JwtClaimsSet claims, Duration lifetime) {
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keyId).type("JWT").build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, lifetime);
    }
}
