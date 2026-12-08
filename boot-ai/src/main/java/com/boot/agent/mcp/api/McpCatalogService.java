package com.boot.agent.mcp.api;

import lombok.Builder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Discovers tools, resources, and prompts concurrently across all configured MCP servers
 * using Java 25 virtual threads and {@link CompletableFuture}.
 */
public interface McpCatalogService {

    CompletableFuture<List<McpServerStatus>> checkServersAsync();

    CompletableFuture<List<McpToolEntry>> listToolsAsync();

    CompletableFuture<List<McpResourceEntry>> listResourcesAsync();

    CompletableFuture<List<McpPromptEntry>> listPromptsAsync();

    String readResource(String uri);

    String renderPrompt(String promptName, Map<String, Object> arguments);

    @Builder
    record McpServerStatus(String serverName, String version, boolean reachable, String message) {
    }

    @Builder
    record McpToolEntry(String serverName, String name, String description) {
    }

    @Builder
    record McpResourceEntry(String serverName, String uri, String name, String mimeType, String description) {
    }

    @Builder
    record McpPromptEntry(String serverName, String name, String description, List<String> argumentNames) {
        public McpPromptEntry {
            argumentNames = argumentNames != null ? List.copyOf(argumentNames) : List.of();
        }
    }
}
