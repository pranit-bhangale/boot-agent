package com.boot.authorization;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthServerSecurityIntegrationTests {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtDecoder jwtDecoder;

    @Test
    void issuesIsolatedMcpTokenForClientAgent() throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .with(httpBasic("boot-ai", "local-dev-secret"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("scope", "mcp:tools:read mcp:tools:execute"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andReturn();

        String accessToken = extractAccessToken(result);
        Jwt jwt = jwtDecoder.decode(accessToken);

        assertThat(jwt.getAudience()).containsExactly("boot-mcp");
        assertThat(jwt.getClaimAsString("client_id")).isEqualTo("boot-ai");
        assertThat(jwt.getClaimAsString("azp")).isEqualTo("boot-ai");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("AGENT_CLIENT");
        assertThat(jwt.getClaimAsStringList("scope")).containsExactlyInAnyOrder("mcp:tools:read", "mcp:tools:execute");
    }

    @Test
    void issuesSeparateAdminTokenForBootAnalytics() throws Exception {
        MvcResult result = mockMvc.perform(post("/oauth2/token")
                        .with(httpBasic("analytics-admin", "analytics-admin-local-secret"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("scope", "analytics:read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.access_token").isNotEmpty())
                .andReturn();

        String accessToken = extractAccessToken(result);
        Jwt jwt = jwtDecoder.decode(accessToken);

        assertThat(jwt.getAudience()).containsExactly("boot-analytics");
        assertThat(jwt.getClaimAsString("client_id")).isEqualTo("analytics-admin");
        assertThat(jwt.getClaimAsString("azp")).isEqualTo("analytics-admin");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("ADMIN");
        assertThat(jwt.getClaimAsStringList("scope")).containsExactly("analytics:read");
    }

    @Test
    void rejectsCrossServiceScopesAndInvalidCredentials() throws Exception {
        mockMvc.perform(post("/oauth2/token")
                        .with(httpBasic("boot-ai", "local-dev-secret"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("scope", "analytics:read"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));

        mockMvc.perform(post("/oauth2/token")
                        .with(httpBasic("analytics-admin", "analytics-admin-local-secret"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("scope", "mcp:tools:read"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));

        mockMvc.perform(post("/oauth2/token")
                        .with(httpBasic("analytics-admin", "wrong-secret"))
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "client_credentials")
                        .param("scope", "analytics:read"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/oauth2/jwks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].kid").value("boot-auth-rsa-1"));
    }

    private static String extractAccessToken(MvcResult result) throws Exception {
        JsonNode root = JsonMapper.shared().readTree(result.getResponse().getContentAsString());
        return root.get("access_token").asString();
    }
}
