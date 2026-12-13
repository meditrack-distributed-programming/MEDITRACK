package ec.edu.uce.meditrack.referrals.adapters.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import ec.edu.uce.meditrack.referrals.domain.FacilityId;
import ec.edu.uce.meditrack.referrals.ports.out.CatalogFacility;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogUnavailableException;
import java.net.SocketTimeoutException;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Asks MS-02 for a facility with {@code GET /api/v1/facilities/{id}}, forwarding the token of the
 * person who is sending the referral. It waits at most the connect and read times of the settings.
 *
 * <p>A facility that does not exist is an answer ({@code empty}). Anything else that goes wrong,
 * such as a timeout, a refused connection, a 5xx or a refused token, is {@link
 * FacilityCatalogUnavailableException}: this service cannot tell whether the destination is valid, so
 * it does not send the referral.
 */
class RestFacilityCatalog implements FacilityCatalogPort {

    private final RestClient client;

    RestFacilityCatalog(CatalogProperties properties) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(properties.connectTimeout());
        requests.setReadTimeout(properties.readTimeout());
        this.client = RestClient.builder()
                .baseUrl(properties.baseUrl().toString())
                .requestFactory(requests)
                .build();
    }

    @Override
    public Optional<CatalogFacility> findById(FacilityId id) {
        try {
            FacilityDto facility = client.get()
                    .uri("/api/v1/facilities/{id}", id.value())
                    .headers(headers -> bearerOfTheCaller().ifPresent(
                            token -> headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token)))
                    .retrieve()
                    .body(FacilityDto.class);
            if (facility == null) {
                throw new FacilityCatalogUnavailableException(
                        "The catalog answered without a body", null);
            }
            return Optional.of(new CatalogFacility(
                    new FacilityId(facility.id()), facility.networkId(), facility.active(),
                    facility.traumatologyEnabled()));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new Refused("The catalog refused the request: " + e.getStatusCode().value(), e);
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof SocketTimeoutException) {
                throw new TimedOut("The catalog took too long to answer", e);
            }
            throw new FacilityCatalogUnavailableException("The catalog is not reachable", e);
        } catch (RestClientException e) {
            throw new FacilityCatalogUnavailableException("The catalog answered with a failure", e);
        }
    }

    /**
     * MS-02 answered 4xx (for example, it refused the token). MS-02 is alive, so this does not count
     * as a failure of the circuit breaker and it is never tried again.
     */
    static final class Refused extends FacilityCatalogUnavailableException {
        Refused(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** MS-02 did not answer in time. It counts as a failure but it is not tried again. */
    static final class TimedOut extends FacilityCatalogUnavailableException {
        TimedOut(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static Optional<String> bearerOfTheCaller() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return Optional.of(token.getToken().getTokenValue());
        }
        return Optional.empty();
    }

    /** The part of the answer of MS-02 that this service uses. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    private record FacilityDto(
            String id, String networkId, boolean active, boolean traumatologyEnabled) {}
}
