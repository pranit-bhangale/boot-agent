package com.boot.mcp.connector.api;

import com.boot.mcp.security.api.CallerContext;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;

/**
 * Generic Service Provider Interface (SPI) for plugging reusable {@code @McpPrompt} templates.
 *
 * @param <ARGS> strongly-typed prompt argument record
 */
public interface PromptConnector<ARGS> {

    ConnectorMetadata metadata();

    default String id() {
        return metadata().id();
    }

    Class<ARGS> argumentType();

    GetPromptResult render(ARGS args, CallerContext caller);
}
