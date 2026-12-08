package com.boot.mcp.prompt.internal;

import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorRegistry;
import com.boot.mcp.prompt.api.PromptRenderEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.McpScopes;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Exposes reusable {@code @McpPrompt} templates with typed {@code @McpArg} arguments and OAuth2 scope enforcement.
 */
@Component
class AgentPrompts {

    private final ConnectorRegistry registry;
    private final CallerContextResolver callerResolver;
    private final ApplicationEventPublisher events;

    AgentPrompts(
            ConnectorRegistry registry,
            CallerContextResolver callerResolver,
            ApplicationEventPublisher events
    ) {
        this.registry = registry;
        this.callerResolver = callerResolver;
        this.events = events;
    }

    @PreAuthorize("hasAuthority('" + McpScopes.PROMPTS_READ + "')")
    @McpPrompt(
            name = "connector-workflow",
            title = "Connector Orchestration Prompt",
            description = "Builds a structured prompt instructing the agent how to use registered MCP connectors safely for a given goal."
    )
    GetPromptResult connectorWorkflowPrompt(
            @McpArg(
                    name = "goal",
                    title = "Task Goal",
                    description = "The objective the agent needs to accomplish using MCP tools",
                    required = true
            ) String goal,
            @McpArg(
                    name = "category",
                    title = "Connector Category",
                    description = "Optional connector category filter (e.g., diagnostics)",
                    required = false
            ) String category
    ) {
        CallerContext caller = this.callerResolver.resolveCurrent();
        String available = this.registry.listCapabilities().stream()
                .filter(m -> category == null || category.isBlank() || m.category().equalsIgnoreCase(category.trim()))
                .map(ConnectorMetadata::id)
                .collect(Collectors.joining(", "));
        if (available.isBlank()) {
            available = "none matching filter";
        }

        String text = """
                Objective: %s
                Caller Subject: %s
                Available Connectors: %s
                Rules:
                1. Inspect connector metadata via boot://catalog/connectors before invoking generic connectors.
                2. Confirm all parameters with the human operator if prompted.
                3. Never fabricate data if a connector returns NOT_AVAILABLE or ERROR.
                """.formatted(goal, caller.subject(), available);

        this.events.publishEvent(PromptRenderEvent.of("connector-workflow", caller.subject()));
        return buildPromptResult("Structured connector workflow prompt", text);
    }

    @PreAuthorize("hasAuthority('" + McpScopes.PROMPTS_READ + "')")
    @McpPrompt(
            name = "diagnostics-brief",
            title = "System Diagnostics Brief",
            description = "Guides the agent to inspect boot-mcp runtime diagnostics and summarize key health metrics."
    )
    GetPromptResult diagnosticsBriefPrompt(
            @McpArg(
                    name = "focusArea",
                    title = "Focus Area",
                    description = "Specific runtime area to inspect (all, runtime, memory, threads)",
                    required = false
            ) String focusArea
    ) {
        CallerContext caller = this.callerResolver.resolveCurrent();
        String area = (focusArea == null || focusArea.isBlank()) ? "all" : focusArea.trim();
        String text = "Run the `system-diagnostics` tool with scope='" + area
                + "' and summarize JVM, memory, and virtual-thread health concisely.";

        this.events.publishEvent(PromptRenderEvent.of("diagnostics-brief", caller.subject()));
        return buildPromptResult("System diagnostics analysis brief", text);
    }

    private static GetPromptResult buildPromptResult(String description, String text) {
        PromptMessage message = PromptMessage.builder(Role.USER, TextContent.builder(text).build()).build();
        return GetPromptResult.builder(List.of(message))
                .description(description)
                .build();
    }
}
