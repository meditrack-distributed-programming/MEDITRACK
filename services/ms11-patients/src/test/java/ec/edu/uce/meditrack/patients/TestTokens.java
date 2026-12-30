package ec.edu.uce.meditrack.patients;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Plays the realm of Keycloak in the tests: serves its public key and signs tokens like Keycloak
 * does (RS256, issuer {@link #ISSUER}, audience meditrack-api). Call {@link #jwksUri()} from a
 * {@code @DynamicPropertySource} and {@link #stop()} after the tests.
 */
public final class TestTokens {

    /** The issuer of the local realm, the default that MS-11 expects. */
    public static final String ISSUER = "http://localhost:8180/realms/meditrack";
    private static final String CERTS = "/realms/meditrack/protocol/openid-connect/certs";

    private final RSAKey key;
    private final HttpServer server;

    public TestTokens() {
        try {
            key = new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
            byte[] body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext(CERTS, exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public String jwksUri() {
        return "http://localhost:" + server.getAddress().getPort() + CERTS;
    }

    public void stop() {
        server.stop(0);
    }

    /** Token of a member of staff with one role, such as ADMIN, working at {@code facilityId}. */
    public String staff(String role, String facilityId) {
        return sign(base(ISSUER).claim("roles", List.of(role))
                .claim("facility_id", facilityId).build());
    }

    /** Token of a patient, with the {@code patient_id} claim that Keycloak reads from the directory. */
    public String patient(String patientId) {
        return sign(base(ISSUER).claim("roles", List.of("PATIENT"))
                .claim("patient_id", patientId).build());
    }

    /** A token signed with the right key but issued by someone other than the realm. */
    public String fromIssuer(String issuer) {
        return sign(base(issuer).claim("roles", List.of("ADMIN")).build());
    }

    private static JWTClaimsSet.Builder base(String issuer) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience("meditrack-api")
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(Duration.ofMinutes(15))))
                .jwtID(UUID.randomUUID().toString());
    }

    private String sign(JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(key));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
