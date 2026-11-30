package ec.edu.uce.meditrack.identity.ports.out;

/** One-way hashing of client secrets. */
public interface SecretHasherPort {

    String hash(String secret);

    boolean matches(String secret, String hash);
}
