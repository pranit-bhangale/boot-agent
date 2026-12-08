package com.boot.agent.mcp.internal;

import com.boot.agent.mcp.api.McpCatalogService;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Virtual-thread concurrent implementation of {@link McpCatalogService}.
 */
@Slf4j
@Service
class DefaultMcpCatalogService implements McpCatalogService {

    private static final long DISCOVERY_TIMEOUT_MS = 5_000L;

    private final ObjectProvider<List<McpSyncClient>> clientsProvider;
    private final ExecutorService virtualExecutor =
            new DelegatingSecurityContextExecutorService(Executors.newVirtualThreadPerTaskExecutor());

    DefaultMcpCatalogService(ObjectProvider<List<McpSyncClient>> clientsProvider) {
        this.clientsProvider = clientsProvider;
    }

    private static String safeServerName(McpSyncClient client) {
        try {
            var info = client.getServerInfo();
            if (info != null && info.name() != null) return info.name();
        } catch (Exception ignored) {
        }
        return client.getClientInfo() != null ? client.getClientInfo().name() : "mcp-server";
    }

    @Override
    public CompletableFuture<List<McpServerStatus>> checkServersAsync() {
        return fanOut(client -> {
            String name = safeServerName(client);
            try {
                client.ping();
                var info = client.getServerInfo();
                return List.of(new McpServerStatus(
                        info != null ? info.name() : name,
                        info != null ? info.version() : "unknown",
                        true, "Reachable"
                ));
            } catch (Exception ex) {
                return List.of(new McpServerStatus(name, "unknown", false, ex.getMessage()));
            }
        });
    }

    @Override
    public CompletableFuture<List<McpToolEntry>> listToolsAsync() {
        return fanOut(client -> {
            String server = safeServerName(client);
            return client.listTools()
                    .tools()
                    .stream()
                    .map(t -> new McpToolEntry(server, t.name(), t.description()))
                    .toList();
        });
    }

    @Override
    public CompletableFuture<List<McpResourceEntry>> listResourcesAsync() {
        return fanOut(client -> {
            String server = safeServerName(client);
            return client.listResources()
                    .resources()
                    .stream()
                    .map(r -> new McpResourceEntry(server, r.uri(), r.name(), r.mimeType(), r.description()))
                    .toList();
        });
    }

    @Override
    public CompletableFuture<List<McpPromptEntry>> listPromptsAsync() {
        return fanOut(client -> {
            String server = safeServerName(client);
            return client.listPrompts()
                    .prompts()
                    .stream()
                    .map(p -> new McpPromptEntry(
                            server,
                            p.name(),
                            p.description(),
                            p.arguments() != null
                                    ? p.arguments()
                                    .stream()
                                    .map(McpSchema.PromptArgument::name)
                                    .toList() : List.of()
                    ))
                    .toList();
        });
    }

    @Override
    public String readResource(String uri) {
        List<McpSyncClient> clients = this.clientsProvider.getIfAvailable(List::of);
        McpSchema.ReadResourceRequest request = McpSchema.ReadResourceRequest.builder(uri).build();
        for (McpSyncClient client : clients) {
            try {
                McpSchema.ReadResourceResult res = client.readResource(request);
                return res.contents().stream()
                        .filter(McpSchema.TextResourceContents.class::isInstance)
                        .map(McpSchema.TextResourceContents.class::cast)
                        .map(McpSchema.TextResourceContents::text)
                        .collect(Collectors.joining("\n"));
            } catch (Exception ex) {
                log.debug("[MCP] readResource uri={} failed on {}: {}", uri, safeServerName(client), ex.getMessage());
            }
        }
        throw new IllegalArgumentException("Resource not found or unreachable: " + uri);
    }

    @Override
    public String renderPrompt(String promptName, Map<String, Object> arguments) {
        List<McpSyncClient> clients = this.clientsProvider.getIfAvailable(List::of);
        Map<String, Object> safeArgs = arguments != null ? arguments : Map.of();
        McpSchema.GetPromptRequest request = McpSchema.GetPromptRequest.builder(promptName)
                .arguments(safeArgs)
                .build();
        for (McpSyncClient client : clients) {
            try {
                McpSchema.GetPromptResult res = client.getPrompt(request);
                return res.messages().stream()
                        .map(m -> m.role() + ": " + (m.content() instanceof McpSchema.TextContent tc ? tc.text() : m.content().toString()))
                        .collect(Collectors.joining("\n"));
            } catch (Exception ex) {
                log.debug("[MCP] getPrompt name={} failed on {}: {}", promptName, safeServerName(client), ex.getMessage());
            }
        }
        throw new IllegalArgumentException("Prompt not found or unreachable: " + promptName);
    }

    private <T> CompletableFuture<List<T>> fanOut(Function<McpSyncClient, List<T>> query) {
        List<McpSyncClient> clients = this.clientsProvider.getIfAvailable(List::of);
        if (clients.isEmpty()) return CompletableFuture.completedFuture(List.of());
        List<CompletableFuture<List<T>>> futures = clients.stream()
                .map(client -> CompletableFuture.supplyAsync(() -> query.apply(client), this.virtualExecutor)
                        .orTimeout(DISCOVERY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                        .exceptionally(ex -> {
                            log.warn("[MCP] [DISCOVERY-FAILED] server={}, reason={}", safeServerName(client), ex.getMessage());
                            return List.of();
                        }))
                .toList();
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> futures.stream()
                        .flatMap(f -> f.join().stream())
                        .toList());
    }
}
