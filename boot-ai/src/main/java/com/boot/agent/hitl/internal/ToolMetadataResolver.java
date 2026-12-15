package com.boot.agent.hitl.internal;

import com.boot.agent.guardrail.api.ToolAllowlistProvider;
import com.boot.agent.hitl.api.HitlProperties;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.mcp.SyncMcpToolCallback;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves canonical tool names, sources, and {@code readOnlyHint} flags from Spring AI
 * {@link ToolCallback}s, MCP tool annotations, and configured {@link HitlProperties}, while
 * dynamically exposing OAuth2-authenticated MCP tools via {@link ToolAllowlistProvider} (OCP).
 */
@Slf4j
@Component
class ToolMetadataResolver implements ToolAllowlistProvider {

    private static final Duration REFRESH_COOLDOWN = Duration.ofSeconds(15);

    private final ObjectProvider<ToolCallbackResolver> toolCallbackResolverProvider;
    private final ObjectProvider<List<McpSyncClient>> mcpClientsProvider;
    private final HitlProperties hitlProperties;
    private final Map<String, Boolean> mcpReadOnlyCache = new ConcurrentHashMap<>();
    private volatile Instant lastRefresh = Instant.EPOCH;

    ToolMetadataResolver(
            ObjectProvider<ToolCallbackResolver> toolCallbackResolverProvider,
            ObjectProvider<List<McpSyncClient>> mcpClientsProvider,
            HitlProperties hitlProperties
    ) {
        this.toolCallbackResolverProvider = toolCallbackResolverProvider;
        this.mcpClientsProvider = mcpClientsProvider;
        this.hitlProperties = hitlProperties;
    }

    @Override
    public boolean isToolAllowed(String toolName) {
        if (toolName == null || toolName.isBlank()) return false;
        String trimmed = toolName.trim();
        if (this.mcpReadOnlyCache.containsKey(trimmed)) {
            return true;
        }
        maybeRefreshMcpCache();
        return this.mcpReadOnlyCache.containsKey(trimmed);
    }

    ResolvedToolInfo resolve(Prompt prompt, String callName) {
        String rawName = callName != null ? callName.trim() : "";
        ToolCallback callback = findCallback(prompt, rawName);

        String effectiveName = rawName;
        String source = rawName.startsWith("boot_mcp") ? "boot-mcp" : "mcp-or-local";
        if (callback instanceof SyncMcpToolCallback mcpCallback) {
            String original = mcpCallback.getOriginalToolName();
            if (original != null && !original.isBlank()) {
                effectiveName = original.trim();
            }
            source = "boot-mcp";
        }

        boolean readOnlyHint = determineReadOnlyHint(rawName, effectiveName, callback);
        return new ResolvedToolInfo(effectiveName, readOnlyHint, source);
    }

    private ToolCallback findCallback(Prompt prompt, String rawName) {
        if (rawName.isEmpty()) return null;
        if (prompt != null && prompt.getOptions() instanceof ToolCallingChatOptions options) {
            List<ToolCallback> promptCallbacks = options.getToolCallbacks();
            if (promptCallbacks != null) {
                for (ToolCallback cb : promptCallbacks) {
                    if (cb != null && cb.getToolDefinition() != null
                            && rawName.equals(cb.getToolDefinition().name())) {
                        return cb;
                    }
                }
            }
        }
        ToolCallbackResolver resolver = this.toolCallbackResolverProvider.getIfAvailable();
        if (resolver != null) {
            try {
                return resolver.resolve(rawName);
            } catch (Exception ex) {
                log.debug("[HITL] Unable to resolve ToolCallback for '{}': {}", rawName, ex.getMessage());
            }
        }
        return null;
    }

    private boolean determineReadOnlyHint(String rawName, String effectiveName, ToolCallback callback) {
        if (callback != null && callback.getToolMetadata() != null
                && callback.getToolMetadata().requiresConfirmation()) {
            return false;
        }
        if (isConfiguredReadOnly(rawName) || isConfiguredReadOnly(effectiveName)) {
            return true;
        }
        Boolean annotated = lookupMcpReadOnlyAnnotation(rawName, effectiveName);
        return Boolean.TRUE.equals(annotated);
    }

    private boolean isConfiguredReadOnly(String name) {
        return name != null && !name.isBlank()
                && this.hitlProperties.autoApprovedReadOnlyTools().contains(name);
    }

    private Boolean lookupMcpReadOnlyAnnotation(String rawName, String effectiveName) {
        Boolean cached = findInCache(rawName, effectiveName);
        if (cached != null) return cached;
        maybeRefreshMcpCache();
        return findInCache(rawName, effectiveName);
    }

    private Boolean findInCache(String rawName, String effectiveName) {
        if (effectiveName != null && this.mcpReadOnlyCache.containsKey(effectiveName)) {
            return this.mcpReadOnlyCache.get(effectiveName);
        }
        if (rawName != null && this.mcpReadOnlyCache.containsKey(rawName)) {
            return this.mcpReadOnlyCache.get(rawName);
        }
        return null;
    }

    private synchronized void maybeRefreshMcpCache() {
        Instant now = Instant.now();
        if (now.isBefore(this.lastRefresh.plus(REFRESH_COOLDOWN))) {
            return;
        }
        List<McpSyncClient> clients = this.mcpClientsProvider.getIfAvailable(List::of);
        for (McpSyncClient client : clients) {
            try {
                McpSchema.ListToolsResult listResult = client.listTools();
                if (listResult == null || listResult.tools() == null) continue;
                for (McpSchema.Tool tool : listResult.tools()) {
                    if (tool == null || tool.name() == null || tool.name().isBlank()) continue;
                    boolean readOnly = tool.annotations() != null
                            && Boolean.TRUE.equals(tool.annotations().readOnlyHint())
                            && !Boolean.TRUE.equals(tool.annotations().destructiveHint());
                    this.mcpReadOnlyCache.put(tool.name().trim(), readOnly);
                }
            } catch (Exception ex) {
                log.debug("[HITL] Skipping MCP tool annotation lookup: {}", ex.getMessage());
            }
        }
        this.lastRefresh = now;
    }

    record ResolvedToolInfo(String effectiveName, boolean readOnlyHint, String source) {
    }
}
