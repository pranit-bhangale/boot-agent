package com.boot.mcp.connector.api;

import lombok.Builder;

import java.util.List;
import java.util.Map;

/**
 * Strongly-typed sample contracts demonstrating generic {@link CapabilityConnector}
 * and {@link AsyncFanOutExecutor} usage.
 */
public final class DiagnosticContracts {

    private DiagnosticContracts() {
    }

    @Builder
    public record DiagnosticQuery(
            String scope,
            boolean includeParallelProbes
    ) {
        public DiagnosticQuery {
            scope = (scope == null || scope.isBlank()) ? "all" : scope.trim().toLowerCase();
        }
    }

    @Builder
    public record ProbeItem(
            String probeName,
            String status,
            Map<String, Object> details,
            long durationMs
    ) {
    }

    @Builder
    public record DiagnosticReport(
            String scope,
            String callerSubject,
            String runtimeThreadType,
            List<ProbeItem> probes
    ) {
        public DiagnosticReport {
            probes = probes != null ? List.copyOf(probes) : List.of();
        }
    }
}
