package com.boot.agent.mcp.internal;

import com.boot.agent.hitl.api.ApprovalDecision;
import com.boot.agent.hitl.api.HitlProperties.ApprovalMode;
import com.boot.agent.hitl.api.ToolApprovalPolicy;
import com.boot.agent.hitl.api.ToolCallApprovalRequest;
import com.boot.agent.hitl.api.WebApprovalService;
import com.boot.agent.mcp.api.McpCatalogService;
import com.boot.agent.mcp.api.McpCatalogService.McpPromptEntry;
import com.boot.agent.mcp.api.McpCatalogService.McpResourceEntry;
import com.boot.agent.mcp.api.McpCatalogService.McpServerStatus;
import com.boot.agent.mcp.api.McpCatalogService.McpToolEntry;
import com.boot.agent.security.api.ClientSecurityProperties;
import com.boot.agent.security.api.TokenProvider;
import com.boot.agent.security.api.TokenProvider.TokenStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;

/**
 * Method-secured operator REST endpoints exposing MCP server status, capability catalog,
 * OAuth2 token diagnostics, and HITL policy/approval controls (isolated to {@code ROLE_ADMIN} + {@code SCOPE_ai-admin:*}).
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN') and hasAuthority('SCOPE_ai-admin:read')")
@RequiredArgsConstructor
class McpAdminController {

    private final McpCatalogService catalogService;
    private final TokenProvider tokenProvider;
    private final ClientSecurityProperties securityProperties;
    private final ToolApprovalPolicy approvalPolicy;
    private final ObjectProvider<WebApprovalService> webApprovalService;

    @GetMapping("/auth/status")
    ResponseEntity<TokenStatus> authStatus() {
        return ResponseEntity.ok(this.tokenProvider.getTokenStatus(this.securityProperties.mcpRegistrationId()));
    }

    @GetMapping("/mcp/servers")
    ResponseEntity<List<McpServerStatus>> servers() {
        return ResponseEntity.ok(this.catalogService.checkServersAsync().join());
    }

    @GetMapping("/mcp/tools")
    ResponseEntity<List<McpToolEntry>> tools() {
        return ResponseEntity.ok(this.catalogService.listToolsAsync().join());
    }

    @GetMapping("/mcp/resources")
    ResponseEntity<List<McpResourceEntry>> resources() {
        return ResponseEntity.ok(this.catalogService.listResourcesAsync().join());
    }

    @GetMapping("/mcp/prompts")
    ResponseEntity<List<McpPromptEntry>> prompts() {
        return ResponseEntity.ok(this.catalogService.listPromptsAsync().join());
    }

    @PreAuthorize("hasRole('ADMIN') and hasAuthority('SCOPE_ai-admin:execute')")
    @PostMapping("/hitl/policy/mode")
    ResponseEntity<PolicyView> setMode(
            @RequestParam ApprovalMode mode,
            @RequestParam(required = false) String conversationId
    ) {
        this.approvalPolicy.setMode(mode);
        return ResponseEntity.ok(currentPolicyView(conversationId));
    }

    @GetMapping("/hitl/policy")
    ResponseEntity<PolicyView> policy(@RequestParam(required = false) String conversationId) {
        return ResponseEntity.ok(currentPolicyView(conversationId));
    }

    @PreAuthorize("hasRole('ADMIN') and hasAuthority('SCOPE_ai-admin:execute')")
    @PostMapping("/hitl/policy/reset")
    ResponseEntity<PolicyView> resetAllowlist(@RequestParam(required = false) String conversationId) {
        this.approvalPolicy.resetSessionAllowlist(conversationId);
        return ResponseEntity.ok(currentPolicyView(conversationId));
    }

    @GetMapping("/hitl/pending")
    ResponseEntity<List<ToolCallApprovalRequest>> pendingApprovals() {
        WebApprovalService service = this.webApprovalService.getIfAvailable();
        return ResponseEntity.ok(service != null ? service.listPending() : List.of());
    }

    @PreAuthorize("hasRole('ADMIN') and hasAuthority('SCOPE_ai-admin:execute')")
    @PostMapping("/hitl/decisions/{toolCallId}")
    ResponseEntity<DecisionResult> submitDecision(
            @PathVariable String toolCallId,
            @Valid @RequestBody DecisionPayload payload
    ) {
        WebApprovalService service = this.webApprovalService.getIfAvailable();
        if (service == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Web HITL approval is disabled.");
        }
        ApprovalDecision decision = switch (payload.action()) {
            case ALLOW_ONCE -> ApprovalDecision.allowOnce();
            case ALLOW_SESSION -> ApprovalDecision.allowSession();
            case DENY -> ApprovalDecision.deny(payload.reason());
            case ABORT -> ApprovalDecision.abort(payload.reason());
        };
        boolean applied = service.submitDecision(toolCallId, decision);
        if (!applied) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pending toolCallId not found.");
        }
        return ResponseEntity.ok(DecisionResult.builder()
                .toolCallId(toolCallId)
                .action(payload.action())
                .applied(true)
                .build());
    }

    private PolicyView currentPolicyView(String conversationId) {
        return PolicyView.builder()
                .mode(this.approvalPolicy.currentMode())
                .sessionAllowlist(this.approvalPolicy.sessionAllowlist(conversationId))
                .build();
    }

    enum DecisionAction {
        ALLOW_ONCE,
        ALLOW_SESSION,
        DENY,
        ABORT
    }

    @Builder
    record DecisionPayload(@NotNull DecisionAction action, String reason) {
    }

    @Builder
    record DecisionResult(String toolCallId, DecisionAction action, boolean applied) {
    }

    @Builder
    record PolicyView(ApprovalMode mode, Set<String> sessionAllowlist) {
    }
}
