package ec.edu.uce.meditrack.identity.adapters.jwt;

import com.nimbusds.jose.jwk.JWKSet;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Publishes the public keys that verify the access tokens (RFC 7517). Other services download them
 * once and check every token locally, without calling MS-01. Private keys are never published.
 */
@RestController
@Tag(name = "Keys")
class JwksController {

    static final String PATH = "/.well-known/jwks.json";

    // Verifiers may keep the keys for a while; a new key is fetched when an unknown kid appears
    private static final Duration CACHE = Duration.ofMinutes(5);

    private final Map<String, Object> body;

    JwksController(JWKSet publishedKeys) {
        // true: public parameters only, even if a private key reached the set by mistake
        this.body = publishedKeys.toJSONObject(true);
    }

    @Operation(summary = "Public keys that verify MediTrack access tokens")
    @GetMapping(path = PATH, produces = "application/json")
    ResponseEntity<Map<String, Object>> keys() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(CACHE).cachePublic())
                .body(body);
    }
}
