package com.boot.mcp.connector.api;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Generic virtual-thread fan-out executor for running independent upstream calls concurrently
 * with bounded timeouts and per-task isolation.
 */
public interface AsyncFanOutExecutor {

    <T> CompletableFuture<List<FanOutResult<T>>> fanOut(List<NamedTask<T>> tasks, Duration timeout);

    <T> CompletableFuture<T> supplyAsync(Supplier<T> task, Duration timeout);

    record NamedTask<T>(String name, Supplier<T> supplier) {
    }

    record FanOutResult<T>(String name, boolean success, T value, String errorMessage, long durationMs) {
        public static <T> FanOutResult<T> ok(String name, T value, long durationMs) {
            return new FanOutResult<>(name, true, value, null, durationMs);
        }

        public static <T> FanOutResult<T> failed(String name, String errorMessage, long durationMs) {
            return new FanOutResult<>(name, false, null, errorMessage, durationMs);
        }
    }
}
