package ec.edu.uce.meditrack.identity.adapters.registry;

import ec.edu.uce.meditrack.identity.domain.NationalIdTakenException;
import ec.edu.uce.meditrack.identity.domain.PatientRegistration;
import ec.edu.uce.meditrack.identity.domain.PatientRegistryUnavailableException;
import ec.edu.uce.meditrack.identity.ports.out.PatientRegistryPort;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Calls the internal API of MS-11 ({@code /internal/v1/patients/{patientId}}) with the shared
 * service token and the correlation id of the request, with connect and read timeouts.
 */
class RestPatientRegistry implements PatientRegistryPort {

    static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_LOG_KEY = "correlation_id";
    private static final String PROFILE = "/internal/v1/patients/{patientId}";

    /** MS-11 is alive but refused the request (4xx): trying again gives the same answer. */
    static final class Refused extends PatientRegistryUnavailableException {
        Refused(int status, Throwable cause) {
            super("HTTP " + status, cause);
        }
    }

    private final RestClient client;
    private final PatientRegistryProperties properties;

    RestPatientRegistry(RestClient.Builder builder, PatientRegistryProperties properties) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.connectTimeout());
        requests.setReadTimeout(properties.readTimeout());
        this.client = builder.baseUrl(properties.url()).requestFactory(requests).build();
        this.properties = properties;
    }

    @Override
    public void createProfile(String patientId, PatientRegistration registration) {
        // The fields of NewPatientRequest of MS-11
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("nationalId", registration.nationalId());
        body.put("givenNames", registration.givenName());
        body.put("surnames", registration.surname());
        body.put("birthDate", registration.birthDate().toString());
        body.put("sex", registration.sex());
        body.put("email", registration.email());
        body.put("homeFacilityId", registration.homeFacilityId());
        try {
            client.put()
                    .uri(PROFILE, patientId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(this::addHeaders)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException answer) {
            if (answer.getStatusCode().isSameCodeAs(HttpStatus.CONFLICT)) {
                throw new NationalIdTakenException();
            }
            throw failure(answer);
        } catch (RestClientException unreachable) {
            throw failure(unreachable);
        }
    }

    @Override
    public void removeProfile(String patientId) {
        try {
            client.delete()
                    .uri(PROFILE, patientId)
                    .headers(this::addHeaders)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException failed) {
            throw failure(failed);
        }
    }

    private void addHeaders(HttpHeaders headers) {
        headers.setBearerAuth(properties.token());
        String correlationId = MDC.get(CORRELATION_LOG_KEY);
        if (correlationId != null) {
            headers.set(CORRELATION_HEADER, correlationId);
        }
    }

    private static PatientRegistryUnavailableException failure(RestClientException failed) {
        if (failed instanceof RestClientResponseException answer) {
            int status = answer.getStatusCode().value();
            return status < 500 ? new Refused(status, answer)
                    : new PatientRegistryUnavailableException("HTTP " + status, answer);
        }
        // The type only: the message can contain the address of the service
        return new PatientRegistryUnavailableException(failed.getClass().getSimpleName(), failed);
    }
}
