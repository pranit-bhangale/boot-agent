package com.boot.agent.hitl.api;

import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Validated configuration properties governing Human-in-the-Loop (HITL) tool approval.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.agent.hitl")
public record HitlProperties(
        @NotNull @DefaultValue("RISK_BASED") ApprovalMode mode,
        @NotNull @DefaultValue("60s") Duration approvalTimeout,
        @DefaultValue("true") boolean webApprovalEnabled,
        @DefaultValue("true") boolean redisPubsubEnabled,
        @DefaultValue("toolSearchTool") List<String> exemptInternalTools,
        List<String> autoApprovedReadOnlyTools
) {
    public enum ApprovalMode {
        STRICT,
        RISK_BASED
    }

    public HitlProperties {
        exemptInternalTools = exemptInternalTools != null ? List.copyOf(exemptInternalTools) : List.of();
        autoApprovedReadOnlyTools = autoApprovedReadOnlyTools != null ? List.copyOf(autoApprovedReadOnlyTools) : List.of();
    }
}
