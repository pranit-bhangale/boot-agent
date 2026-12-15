package com.boot.agent.guardrail.api;

/**
 * Extension SPI allowing trusted dynamic tool registries (such as OAuth2-authenticated MCP servers)
 * to authorize discovered tool names without modifying static guardrail configuration.
 */
@FunctionalInterface
public interface ToolAllowlistProvider {

    boolean isToolAllowed(String toolName);
}
