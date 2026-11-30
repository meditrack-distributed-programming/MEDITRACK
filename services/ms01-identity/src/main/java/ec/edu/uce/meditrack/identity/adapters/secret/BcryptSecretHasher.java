package ec.edu.uce.meditrack.identity.adapters.secret;

import ec.edu.uce.meditrack.identity.ports.out.SecretHasherPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** BCrypt: slow on purpose and salted, so a stolen hash is of little use. */
class BcryptSecretHasher implements SecretHasherPort {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public String hash(String secret) {
        return encoder.encode(secret);
    }

    @Override
    public boolean matches(String secret, String hash) {
        return encoder.matches(secret, hash);
    }
}
