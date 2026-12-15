package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import jakarta.validation.Validator;

import java.util.List;

/**
 * Template Method base class for concrete {@code @McpPrompt} connectors implementing {@link PromptConnector}.
 * Subclasses live inside the {@code prompt} module alongside their {@code @McpPrompt} template.
 *
 * @param <ARGS> strongly-typed prompt argument record
 */
public abstract class AbstractPromptConnector<ARGS>
        extends AbstractConnectorSupport implements PromptConnector<ARGS> {

    protected AbstractPromptConnector(CallerContextResolver callerResolver, Validator validator) {
        super(callerResolver, validator);
    }

    protected final GetPromptResult renderPrompt(String promptName, ARGS args) {
        CallerContext caller = resolveCaller();
        GetPromptResult result = render(args, caller);
        afterPromptRender(promptName, caller);
        return result;
    }

    @Override
    public GetPromptResult render(ARGS args, CallerContext caller) {
        validateInput(metadata().id(), args);
        CallerContext effectiveCaller = caller != null ? caller : CallerContext.ANONYMOUS;
        RenderedPrompt content = doRender(args, effectiveCaller);
        PromptMessage message = PromptMessage.builder(Role.USER, TextContent.builder(content.text()).build()).build();
        return GetPromptResult.builder(List.of(message))
                .description(content.description())
                .build();
    }

    protected void afterPromptRender(String promptName, CallerContext caller) {
    }

    protected abstract RenderedPrompt doRender(ARGS args, CallerContext caller);

    public record RenderedPrompt(String description, String text) {
    }
}
