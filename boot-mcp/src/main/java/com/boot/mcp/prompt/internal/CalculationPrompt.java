package com.boot.mcp.prompt.internal;

import com.boot.mcp.connector.api.AbstractPromptConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.prompt.api.PromptRenderEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.CalculationSupport.CalculationPromptArgs;
import com.boot.mcp.shared.api.McpScopes;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Calculation {@code @McpPrompt} and its {@link AbstractPromptConnector} live together in {@code prompt}.
 */
@Component
class CalculationPrompt extends AbstractPromptConnector<CalculationPromptArgs> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("calculation-brief")
            .name("Guided Calculation Prompt")
            .description("Guides the agent to inspect supported operators and evaluate a mathematical expression accurately.")
            .category("calculation")
            .cacheable(false)
            .build();

    private final ApplicationEventPublisher events;

    CalculationPrompt(
            CallerContextResolver callerResolver,
            Validator validator,
            ApplicationEventPublisher events
    ) {
        super(callerResolver, validator);
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.PROMPTS_READ + "')")
    @McpPrompt(
            name = "calculation-brief",
            title = "Guided Calculation Prompt",
            description = "Builds a structured prompt instructing the agent to verify operators and evaluate an expression."
    )
    GetPromptResult calculationBriefPrompt(
            @McpArg(
                    name = "expression",
                    title = "Expression",
                    description = "Mathematical expression to evaluate (e.g. '(125 * 4) + sqrt(144)')",
                    required = true
            ) String expression,
            @McpArg(
                    name = "precision",
                    title = "Decimal Precision",
                    description = "Optional decimal precision from 0 to 10 (default 4)",
                    required = false
            ) String precision
    ) {
        return renderPrompt("calculation-brief", new CalculationPromptArgs(expression, precision));
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<CalculationPromptArgs> argumentType() {
        return CalculationPromptArgs.class;
    }

    @Override
    protected RenderedPrompt doRender(CalculationPromptArgs args, CallerContext caller) {
        String text = """
                Evaluate the mathematical expression `%s` with decimal precision=%s using the `calculate` tool \
                (you can inspect supported operators and functions via resource `boot://calculation/formulas`). \
                Present the original expression and the computed result clearly, and respect HITL confirmation if prompted.\
                """.formatted(args.expression(), args.precision());
        return new RenderedPrompt("Guided mathematical calculation workflow", text);
    }

    @Override
    protected void afterPromptRender(String promptName, CallerContext caller) {
        this.events.publishEvent(PromptRenderEvent.of(promptName, caller.subject()));
    }
}
