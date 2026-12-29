package ec.edu.uce.meditrack.identity.adapters.web;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.context.annotation.Configuration;

/** Title of the API description shown by Swagger UI. */
@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(
        info = @Info(
                title = "MediTrack MS-01 Identity and Access",
                version = "v1",
                description = "Patient self-registration in Active Directory and verification of the email. "
                        + "Sign-in and access tokens are issued by Keycloak."))
class OpenApiConfig {}
