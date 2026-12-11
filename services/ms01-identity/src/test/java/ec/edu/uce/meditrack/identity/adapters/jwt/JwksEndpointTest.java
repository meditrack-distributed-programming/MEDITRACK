package ec.edu.uce.meditrack.identity.adapters.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import ec.edu.uce.meditrack.identity.TestcontainersConfiguration;
import ec.edu.uce.meditrack.identity.domain.Account;
import ec.edu.uce.meditrack.identity.domain.Role;
import ec.edu.uce.meditrack.identity.ports.out.TokenIssuerPort;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

/** The published keys, read over HTTP as another service reads them. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Tag("functional")
class JwksEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RSAKey tokenSigningKey;

    @Autowired
    private TokenIssuerPort tokens;

    @Test
    void publishesThePublicKeyWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=300, public"))
                .andExpect(jsonPath("$.keys.length()").value(1))
                .andExpect(jsonPath("$.keys[0].kid").value(tokenSigningKey.getKeyID()))
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
                .andExpect(jsonPath("$.keys[0].use").value("sig"))
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"))
                // Private parameters of an RSA key must never be published
                .andExpect(jsonPath("$.keys[0].d").doesNotExist())
                .andExpect(jsonPath("$.keys[0].p").doesNotExist())
                .andExpect(jsonPath("$.keys[0].q").doesNotExist());
    }

    @Test
    void verifiesATokenWithThePublishedKeysOnly() throws Exception {
        String published = mockMvc.perform(get("/.well-known/jwks.json"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        Account account = new Account(UUID.randomUUID(), "physician01", UUID.randomUUID(), true,
                Set.of(Role.ORIGINATING_PHYSICIAN), "center-a", null);

        Jwt token = NimbusJwtDecoder
                .withJwkSource(new ImmutableJWKSet<SecurityContext>(JWKSet.parse(published)))
                .build()
                .decode(tokens.issue(account).value());

        assertThat(token.getSubject()).isEqualTo(account.id().toString());
    }

    @Test
    void acceptsOnlyGet() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/.well-known/jwks.json"))
                .andExpect(status().isUnauthorized());
    }
}
