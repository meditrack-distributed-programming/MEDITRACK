package ec.edu.uce.meditrack.identity.adapters.registry;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the internal API of the patient registry (MS-11) is.
 *
 * @param url base address of MS-11, never published by API Gateway
 * @param token shared service token, the same value as {@code MS11_INTERNAL_TOKEN} of MS-11; taken
 *     from a secret, never from Git. Empty makes MS-11 refuse the call, so the registration answers
 *     503 and leaves nothing behind
 * @param connectTimeout limit to open the connection
 * @param readTimeout limit to receive the answer
 */
@ConfigurationProperties("meditrack.patient-registry")
public record PatientRegistryProperties(
        @DefaultValue("http://localhost:8091") String url,
        @DefaultValue("") String token,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout) {

    /** The token never appears in the text form. */
    @Override
    public String toString() {
        return "PatientRegistryProperties[url=" + url + ", token=***]";
    }
}
