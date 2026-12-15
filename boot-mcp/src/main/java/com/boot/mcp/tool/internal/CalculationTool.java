package com.boot.mcp.tool.internal;

import com.boot.mcp.connector.api.AbstractToolConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.CalculationSupport;
import com.boot.mcp.shared.api.CalculationSupport.CalculationRequest;
import com.boot.mcp.shared.api.CalculationSupport.CalculationResult;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Calculation {@code @McpTool} and its {@link AbstractToolConnector} live together in {@code tool},
 * evaluating mathematical expressions and recording results into the calculation history ledger (HITL-gated execution).
 */
@Component
class CalculationTool extends AbstractToolConnector<CalculationRequest, CalculationResult> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("calculate")
            .name("Mathematical Calculation Engine")
            .description("Evaluates mathematical expressions and records calculation history (requires HITL approval).")
            .category("calculation")
            .timeout(Duration.ofSeconds(5))
            .cacheable(false)
            .build();

    private final ApplicationEventPublisher events;

    CalculationTool(
            ResilientConnectorRunner runner,
            CallerContextResolver callerResolver,
            Validator validator,
            ApplicationEventPublisher events
    ) {
        super(runner, callerResolver, validator);
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.TOOLS_EXECUTE + "')")
    @McpTool(
            name = "calculate",
            title = "Calculate Mathematical Expression",
            description = "Evaluates a math expression (supports +, -, *, /, %, ^, sqrt, abs, round, sin, cos, log, min, max, pi, e) and records it in calculation history; requires HITL confirmation.",
            annotations = @McpAnnotations(
                    title = "Calculate Mathematical Expression",
                    readOnlyHint = false,
                    destructiveHint = false,
                    idempotentHint = false,
                    openWorldHint = false
            )
    )
    String calculate(
            @McpToolParam(description = "Mathematical expression to evaluate (e.g. '(125 * 4) + sqrt(144)')", required = true)
            String expression,
            @McpToolParam(description = "Decimal precision from 0 to 10 (default 4)", required = false)
            Integer precision
    ) {
        return invokeTool("calculate", new CalculationRequest(expression, precision));
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<CalculationRequest> requestType() {
        return CalculationRequest.class;
    }

    @Override
    public Class<CalculationResult> responseType() {
        return CalculationResult.class;
    }

    @Override
    protected CalculationResult doExecute(CalculationRequest request, CallerContext caller) {
        return CalculationSupport.evaluateAndRecord(request, METADATA.id());
    }

    @Override
    protected void afterToolExecution(
            String toolName, String connectorId, CallerContext caller,
            McpEnvelope<CalculationResult> envelope, long durationMs
    ) {
        this.events.publishEvent(ToolExecutionEvent.of(
                toolName, connectorId, caller.subject(), envelope.status().name(), durationMs
        ));
    }
}
