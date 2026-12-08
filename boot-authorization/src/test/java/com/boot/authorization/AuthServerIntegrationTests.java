package com.boot.authorization;

import com.boot.authorization.shared.api.AuthServerProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthServerIntegrationTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtDecoder jwtDecoder;

    @Autowired
    AuthServerProperties authServerProperties;

    @Test
    void issuesCustomizedJwtWithAudienceScopesAndRoles() throws Exception {
        String basicAuth = "Basic " + Base64.getEncoder()
                .encodeToString("client-agent:local-dev-secret".getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .header(HttpHeaders.AUTHORIZATION, basicAuth)
                        .contentType("application/x-www-form-urlencoded")
                        .param("grant_type", "client_credentials")
                        .param("scope", "mcp:tools:read mcp:tools:execute mcp:resources:read mcp:prompts:read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andReturn();

        JsonNode json = JsonMapper.shared().readTree(result.getResponse().getContentAsString());
        String rawToken = json.get("access_token").asText();

        Jwt jwt = jwtDecoder.decode(rawToken);
        assertThat(jwt.getAudience()).contains("boot-mcp");
        assertThat(jwt.getClaimAsString("client_id")).isEqualTo("client-agent");
        assertThat(jwt.getClaimAsString("tenant_id")).isEqualTo("default");
        assertThat(jwt.getClaimAsStringList("roles")).contains("AGENT_CLIENT");
        assertThat(jwt.getClaimAsStringList("scope"))
                .contains("mcp:tools:read", "mcp:tools:execute", "mcp:resources:read", "mcp:prompts:read");
        assertThat(authServerProperties.jwk().keyId()).isNotBlank();
    }

    @Test
    void rejectsInvalidClientSecretAndExposesJwksAndOidcMetadata() throws Exception {
        String badAuth = "Basic " + Base64.getEncoder()
                .encodeToString("client-agent:wrong-secret".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(post("/oauth2/token")
                        .header(HttpHeaders.AUTHORIZATION, badAuth)
                        .contentType("application/x-www-form-urlencoded")
                        .param("grant_type", "client_credentials"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/oauth2/jwks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kty").value("RSA"));

        mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("http://localhost:9000"));
    }

    @Test
    void issuesAudienceScopedJwtForBootAnalyticsClient() throws Exception {
        String analyticsAuth = "Basic " + Base64.getEncoder()
                .encodeToString("analytics-reader:analytics-local-secret".getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .header(HttpHeaders.AUTHORIZATION, analyticsAuth)
                        .contentType("application/x-www-form-urlencoded")
                        .param("grant_type", "client_credentials")
                        .param("scope", "analytics:read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andReturn();

        JsonNode json = JsonMapper.shared().readTree(result.getResponse().getContentAsString());
        Jwt jwt = jwtDecoder.decode(json.get("access_token").asText());
        assertThat(jwt.getAudience()).containsExactly("boot-analytics");
        assertThat(jwt.getClaimAsStringList("scope")).containsExactly("analytics:read");
        assertThat(jwt.getClaimAsStringList("roles")).contains("ANALYTICS_READER");
    }
}
