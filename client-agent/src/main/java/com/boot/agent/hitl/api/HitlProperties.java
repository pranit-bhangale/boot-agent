package com.boot.agent.hitl.api;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Validated configuration properties governing Human-in-the-Loop (HITL) tool approval.
 */
@Validated
@ConfigurationProperties(prefix = "boot.agent.hitl")
public record HitlProperties(
        @NotNull @DefaultValue("STRICT") ApprovalMode mode,
        @DefaultValue("60s") Duration approvalTimeout,
        List<String> exemptInternalTools,
        List<String> autoApprovedReadOnlyTools
) {
    public enum ApprovalMode {
        STRICT,
        RISK_BASED
    }

    public HitlProperties {
        if (mode == null) mode = ApprovalMode.STRICT;
        if (approvalTimeout == null || approvalTimeout.isNegative() || approvalTimeout.isZero()) {
            approvalTimeout = Duration.ofSeconds(60);
        }
        exemptInternalTools = exemptInternalTools != null
                ? List.copyOf(exemptInternalTools)
                : List.of("toolSearchTool");
        autoApprovedReadOnlyTools = autoApprovedReadOnlyTools != null
                ? List.copyOf(autoApprovedReadOnlyTools)
                : List.of();
    }
}
