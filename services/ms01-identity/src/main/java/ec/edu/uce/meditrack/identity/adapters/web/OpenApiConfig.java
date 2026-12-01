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
                description = "Sign-in with Active Directory and issue of MediTrack access tokens."))
class OpenApiConfig {}
