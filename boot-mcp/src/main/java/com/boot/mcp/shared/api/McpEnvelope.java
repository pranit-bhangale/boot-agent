package com.boot.mcp.shared.api;

import lombok.Builder;

/**
 * Standardized generic envelope returned by all MCP tools, resources, and connectors.
 *
 * @param <T> payload type
 */
@Builder(toBuilder = true)
public record McpEnvelope<T>(
        Status status,
        String source,
        int count,
        T data,
        String message,
        ExecutionMeta meta
) {
    public enum Status {
        SUCCESS,
        PARTIAL,
        NOT_AVAILABLE,
        DENIED,
        ERROR
    }

    public static <T> McpEnvelope<T> success(String source, int count, T data, ExecutionMeta meta) {
        return McpEnvelope.<T>builder()
                .status(Status.SUCCESS)
                .source(source)
                .count(count)
                .data(data)
                .message("Operation completed successfully.")
                .meta(meta)
                .build();
    }

    public static <T> McpEnvelope<T> partial(String source, int count, T data, String message, ExecutionMeta meta) {
        return McpEnvelope.<T>builder()
                .status(Status.PARTIAL)
                .source(source)
                .count(count)
                .data(data)
                .message(safeMessage(message, "Partial data retrieved."))
                .meta(meta)
                .build();
    }

    public static <T> McpEnvelope<T> notAvailable(String source, String message, ExecutionMeta meta) {
        return McpEnvelope.<T>builder()
                .status(Status.NOT_AVAILABLE)
                .source(source)
                .count(0)
                .message(safeMessage(message, "Requested data is currently not available."))
                .meta(meta)
                .build();
    }

    public static <T> McpEnvelope<T> error(String source, String message, ExecutionMeta meta) {
        return McpEnvelope.<T>builder()
                .status(Status.ERROR)
                .source(source)
                .count(0)
                .message(safeMessage(message, "Connector execution failed."))
                .meta(meta)
                .build();
    }

    private static String safeMessage(String msg, String fallback) {
        return (msg != null && !msg.isBlank()) ? msg : fallback;
    }
}
