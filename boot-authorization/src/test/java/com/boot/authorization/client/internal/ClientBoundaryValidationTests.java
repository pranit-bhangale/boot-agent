package com.boot.authorization.client.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.boot.authorization.shared.api.AuthServerProperties.ClientSpec;
import com.boot.authorization.shared.api.AuthServerProperties.JwkSpec;
import com.boot.authorization.shared.api.AuthServerProperties.ResourceServerSpec;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientBoundaryValidationTests {

    private final AudienceScopeBoundaryValidator validator = new AudienceScopeBoundaryValidator();

    @Test
    void acceptsValidClientAudienceAndScopePrefixes() {
        AuthServerProperties props = new AuthServerProperties(
                "http://localhost:9000",
                Duration.ofMinutes(30),
                new JwkSpec("k1", null, null, null, null, true),
                Map.of(
                        "boot-mcp", new ResourceServerSpec("mcp:"),
                        "boot-analytics", new ResourceServerSpec("analytics:")
                ),
                Map.of(
                        "boot-ai", new ClientSpec("secret-1", "default", List.of("boot-mcp"), List.of("mcp:tools:read"), List.of("AGENT_CLIENT")),
                        "analytics-admin", new ClientSpec("secret-2", "default", List.of("boot-analytics"), List.of("analytics:read"), List.of("ADMIN"))
                )
        );

        assertThatCode(() -> props.clients().forEach((id, spec) -> validator.validate(id, spec, props)))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsCrossAudienceScopesUnknownAudiencesAndPartialKeys() {
        AuthServerProperties mismatchedScope = new AuthServerProperties(
                "http://localhost:9000",
                Duration.ofMinutes(30),
                new JwkSpec("k1", null, null, null, null, true),
                Map.of(
                        "boot-mcp", new ResourceServerSpec("mcp:"),
                        "boot-analytics", new ResourceServerSpec("analytics:")
                ),
                Map.of(
                        "boot-ai", new ClientSpec("secret-1", "default", List.of("boot-mcp"), List.of("analytics:read"), List.of("AGENT_CLIENT"))
                )
        );

        assertThatThrownBy(() -> mismatchedScope.clients().forEach((id, spec) -> validator.validate(id, spec, mismatchedScope)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("analytics:read");

        AuthServerProperties unknownAudience = new AuthServerProperties(
                "http://localhost:9000",
                Duration.ofMinutes(30),
                new JwkSpec("k1", null, null, null, null, true),
                Map.of("boot-mcp", new ResourceServerSpec("mcp:")),
                Map.of(
                        "analytics-admin", new ClientSpec("secret-2", "default", List.of("boot-analytics"), List.of("analytics:read"), List.of("ADMIN"))
                )
        );

        assertThatThrownBy(() -> unknownAudience.clients().forEach((id, spec) -> validator.validate(id, spec, unknownAudience)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("boot-analytics");

        assertThat(new JwkSpec("k1", "key/public.pem", null, null, null, false).isPartial()).isTrue();
    }
}
