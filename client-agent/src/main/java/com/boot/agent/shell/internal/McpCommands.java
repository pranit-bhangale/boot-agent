package com.boot.agent.shell.internal;

import com.boot.agent.mcp.api.McpCatalogService;
import com.boot.agent.shared.api.AgentJsonSupport;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Spring Shell 4.0 commands to inspect connected MCP servers, tools, resources, and prompts.
 */
@Component
class McpCommands {

    private final McpCatalogService catalog;

    McpCommands(McpCatalogService catalog) {
        this.catalog = catalog;
    }

    @Command(name = "mcp-servers", group = "MCP", description = "Check connectivity to all configured MCP servers")
    String servers() {
        List<McpCatalogService.McpServerStatus> statuses = this.catalog.checkServersAsync().join();
        if (statuses.isEmpty()) {
            return "No MCP servers configured or initialized.";
        }
        StringBuilder sb = new StringBuilder("MCP Servers:\n");
        for (var s : statuses) {
            sb.append(" - ").append(s.serverName())
                    .append(" (v").append(s.version()).append("): ")
                    .append(s.reachable() ? "UP" : "DOWN")
                    .append(" [").append(s.message()).append("]\n");
        }
        return sb.toString();
    }

    @Command(name = "mcp-tools", group = "MCP", description = "List tools exposed by connected MCP servers")
    String tools(
            @Option(shortName = 'f', longName = "filter", description = "Optional name substring filter", defaultValue = "")
            String filter
    ) {
        List<McpCatalogService.McpToolEntry> tools = this.catalog.listToolsAsync().join();
        String q = filter != null ? filter.trim().toLowerCase() : "";
        List<McpCatalogService.McpToolEntry> filtered = tools.stream()
                .filter(t -> q.isEmpty() || t.name().toLowerCase().contains(q))
                .toList();
        if (filtered.isEmpty()) {
            return "No MCP tools found.";
        }
        StringBuilder sb = new StringBuilder("MCP Tools (" + filtered.size() + "):\n");
        for (var t : filtered) {
            sb.append(" - [").append(t.serverName()).append("] ").append(t.name())
                    .append(": ").append(t.description()).append("\n");
        }
        return sb.toString();
    }

    @Command(name = "mcp-resources", group = "MCP", description = "List resources exposed by connected MCP servers")
    String resources() {
        var resources = this.catalog.listResourcesAsync().join();
        if (resources.isEmpty()) {
            return "No MCP resources found.";
        }
        StringBuilder sb = new StringBuilder("MCP Resources (" + resources.size() + "):\n");
        for (var r : resources) {
            sb.append(" - [").append(r.serverName()).append("] ").append(r.uri())
                    .append(" (").append(r.mimeType()).append("): ").append(r.description()).append("\n");
        }
        return sb.toString();
    }

    @Command(name = "mcp-read", group = "MCP", description = "Read an MCP resource by URI")
    String readResource(
            @Option(shortName = 'u', longName = "uri", description = "Resource URI (e.g. boot://catalog/connectors)", required = true)
            String uri
    ) {
        return AgentJsonSupport.toPrettyJson(this.catalog.readResource(uri));
    }

    @Command(name = "mcp-prompts", group = "MCP", description = "List prompts exposed by connected MCP servers")
    String prompts() {
        var prompts = this.catalog.listPromptsAsync().join();
        if (prompts.isEmpty()) {
            return "No MCP prompts found.";
        }
        StringBuilder sb = new StringBuilder("MCP Prompts (" + prompts.size() + "):\n");
        for (var p : prompts) {
            sb.append(" - [").append(p.serverName()).append("] ").append(p.name())
                    .append(" args=").append(p.argumentNames())
                    .append(": ").append(p.description()).append("\n");
        }
        return sb.toString();
    }

    @Command(name = "mcp-prompt", group = "MCP", description = "Render an MCP prompt template with key=value arguments")
    String renderPrompt(
            @Option(shortName = 'n', longName = "name", description = "Prompt name", required = true)
            String name,
            @Option(shortName = 'a', longName = "args", description = "Comma-separated key=value pairs", defaultValue = "")
            String args
    ) {
        Map<String, Object> parsed = new LinkedHashMap<>();
        if (args != null && !args.isBlank()) {
            for (String pair : args.split(",")) {
                int idx = pair.indexOf('=');
                if (idx > 0) {
                    parsed.put(pair.substring(0, idx).trim(), pair.substring(idx + 1).trim());
                }
            }
        }
        return this.catalog.renderPrompt(name, parsed);
    }
}
