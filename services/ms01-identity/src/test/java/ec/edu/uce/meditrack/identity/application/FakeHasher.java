package ec.edu.uce.meditrack.identity.application;

import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import java.util.List;

/** A readable stand-in for the hashing, which records every comparison. */
record FakeHasher(List<String> comparisons) implements SecretHasherPort {

    @Override
    public String hash(String secret) {
        return "hashed:" + secret;
    }

    @Override
    public boolean matches(String secret, String hash) {
        comparisons.add(hash);
        return hash.equals(hash(secret));
    }
}
