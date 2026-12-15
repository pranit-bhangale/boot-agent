package com.boot.mcp.shared.api;

/**
 * Canonical OAuth2 scope and authority constants enforced across MCP tools, resources, and prompts.
 */
public final class McpScopes {

    private McpScopes() {
    }

    public static final String TOOLS_READ = "SCOPE_mcp:tools:read";
    public static final String TOOLS_EXECUTE = "SCOPE_mcp:tools:execute";
    public static final String TOOLS_WRITE = "SCOPE_mcp:tools:write";
    public static final String RESOURCES_READ = "SCOPE_mcp:resources:read";
    public static final String PROMPTS_READ = "SCOPE_mcp:prompts:read";
}
