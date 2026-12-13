package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.AsyncFanOutExecutor;
import com.boot.mcp.connector.api.AsyncFanOutExecutor.FanOutResult;
import com.boot.mcp.connector.api.AsyncFanOutExecutor.NamedTask;
import com.boot.mcp.connector.api.CapabilityConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorMetadata.RiskLevel;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticQuery;
import com.boot.mcp.connector.api.DiagnosticContracts.DiagnosticReport;
import com.boot.mcp.connector.api.DiagnosticContracts.ProbeItem;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Reference {@link CapabilityConnector} showcasing Java 25 virtual-thread parallel fan-out
 * via {@link AsyncFanOutExecutor} and {@link CompletableFuture}.
 */
@Service
class SystemDiagnosticConnector implements CapabilityConnector<DiagnosticQuery, DiagnosticReport> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("system-diagnostics")
            .name("System Diagnostics")
            .description("Runs parallel runtime, memory, and thread probes on Java 25 virtual threads.")
            .category("diagnostics")
            .riskLevel(RiskLevel.READ_ONLY)
            .requiredScope(McpScopes.TOOLS_EXECUTE)
            .timeout(Duration.ofSeconds(10))
            .cacheable(false)
            .build();

    private final ResilientConnectorRunner runner;
    private final AsyncFanOutExecutor fanOutExecutor;

    SystemDiagnosticConnector(ResilientConnectorRunner runner, AsyncFanOutExecutor fanOutExecutor) {
        this.runner = runner;
        this.fanOutExecutor = fanOutExecutor;
    }

    private static List<NamedTask<Map<String, Object>>> buildProbeTasks(DiagnosticQuery query) {
        NamedTask<Map<String, Object>> jvmProbe = new NamedTask<>("jvm-runtime", () -> Map.of(
                "javaVersion", Runtime.version().toString(),
                "availableProcessors", Runtime.getRuntime().availableProcessors(),
                "uptimeMs", ManagementFactory.getRuntimeMXBean().getUptime(),
                "isVirtualThread", Thread.currentThread().isVirtual()
        ));
        if (!query.includeParallelProbes()) {
            return List.of(jvmProbe);
        }
        NamedTask<Map<String, Object>> memoryProbe = new NamedTask<>("jvm-memory", () -> {
            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
            long maxMb = rt.maxMemory() / (1024 * 1024);
            return Map.of("usedMemoryMb", usedMb, "maxMemoryMb", maxMb);
        });
        NamedTask<Map<String, Object>> threadProbe = new NamedTask<>("jvm-threads", () -> Map.of(
                "liveThreadCount", ManagementFactory.getThreadMXBean().getThreadCount(),
                "daemonThreadCount", ManagementFactory.getThreadMXBean().getDaemonThreadCount()
        ));
        return List.of(jvmProbe, memoryProbe, threadProbe);
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<DiagnosticQuery> requestType() {
        return DiagnosticQuery.class;
    }

    @Override
    public Class<DiagnosticReport> responseType() {
        return DiagnosticReport.class;
    }

    @Override
    public CompletableFuture<McpEnvelope<DiagnosticReport>> executeAsync(DiagnosticQuery request, CallerContext caller) {
        DiagnosticQuery effective = request != null
                ? request : DiagnosticQuery.builder().scope("all").includeParallelProbes(true).build();
        return this.runner.run(
                METADATA, effective, caller,
                q -> "%s:%s".formatted(q.scope(), q.includeParallelProbes()),
                () -> {
            List<NamedTask<Map<String, Object>>> tasks = buildProbeTasks(effective);
            List<FanOutResult<Map<String, Object>>> results = this.fanOutExecutor
                    .fanOut(tasks, Duration.ofSeconds(5))
                    .join();
            List<ProbeItem> probes = results.stream()
                    .map(r -> ProbeItem.builder()
                            .probeName(r.name())
                            .status(r.success() ? "UP" : "FAILED")
                            .details(r.success() ? r.value() : Map.of("error", String.valueOf(r.errorMessage())))
                            .durationMs(r.durationMs())
                            .build())
                    .toList();
            String threadType = Thread.currentThread().isVirtual() ? "virtual-thread" : "platform-thread";
            return DiagnosticReport.builder()
                    .scope(effective.scope())
                    .callerSubject(caller.subject())
                    .runtimeThreadType(threadType)
                    .probes(probes)
                    .build();
        });
    }
}
