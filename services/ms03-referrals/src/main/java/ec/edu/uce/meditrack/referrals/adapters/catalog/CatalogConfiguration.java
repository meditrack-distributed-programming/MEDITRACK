package ec.edu.uce.meditrack.referrals.adapters.catalog;

import ec.edu.uce.meditrack.referrals.ports.out.FacilityCatalogPort;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the adapter of the facility catalog. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CatalogProperties.class)
class CatalogConfiguration {

    @Bean
    FacilityCatalogPort facilityCatalog(CatalogProperties properties) {
        return new RestFacilityCatalog(properties);
    }
}
