package com.boot.agent.shell.internal;

import com.boot.agent.guardrail.api.GuardrailProperties;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

/**
 * Spring Shell 4.0 commands to inspect and manage HITL approval policies and guardrails.
 */
@Component
class PolicyCommands {

    private final ToolApprovalPolicy approvalPolicy;
    private final GuardrailProperties guardrailProperties;

    PolicyCommands(ToolApprovalPolicy approvalPolicy, GuardrailProperties guardrailProperties) {
        this.approvalPolicy = approvalPolicy;
        this.guardrailProperties = guardrailProperties;
    }

    @Command(name = "policy-status", group = "Policy", description = "Show HITL approval mode, session allowlist, and guardrail status")
    String status() {
        return """
                HITL Mode         : %s
                Session Allowlist : %s
                Guardrails Enabled: %s (strictMode=%s)
                """.formatted(
                this.approvalPolicy.currentMode(),
                this.approvalPolicy.sessionAllowlist(),
                this.guardrailProperties.enabled(),
                this.guardrailProperties.strictMode()
        );
    }

    @Command(name = "policy-mode", group = "Policy", description = "Switch HITL mode (STRICT or RISK_BASED)")
    String setMode(
            @Option(shortName = 'm', longName = "mode", description = "STRICT or RISK_BASED", required = true)
            ApprovalMode mode
    ) {
        this.approvalPolicy.setMode(mode);
        return "HITL approval mode set to: " + mode;
    }

    @Command(name = "policy-reset", group = "Policy", description = "Clear all tools approved for the current session")
    String resetAllowlist() {
        this.approvalPolicy.resetSessionAllowlist();
        return "Session tool allowlist cleared.";
    }
}
