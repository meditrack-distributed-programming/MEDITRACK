package ec.edu.uce.meditrack.referrals.adapters.catalog;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the catalog of facilities (MS-02) is and how long MS-03 waits for it.
 *
 * @param baseUrl address of MS-02: the internal load balancer in AWS, a local address otherwise
 * @param connectTimeout time limit to connect
 * @param readTimeout time limit to receive the answer
 */
@ConfigurationProperties("meditrack.catalog")
record CatalogProperties(
        @DefaultValue("http://localhost:8082") URI baseUrl,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("3s") Duration readTimeout) {}
