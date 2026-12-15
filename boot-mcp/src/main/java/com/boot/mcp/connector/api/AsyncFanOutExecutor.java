package com.boot.mcp.connector.api;

import lombok.Builder;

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

    @Builder
    record NamedTask<T>(String name, Supplier<T> supplier) {
    }

    @Builder
    record FanOutResult<T>(String name, boolean success, T value, String errorMessage, long durationMs) {
        public static <T> FanOutResult<T> ok(String name, T value, long durationMs) {
            return FanOutResult.<T>builder()
                    .name(name)
                    .success(true)
                    .value(value)
                    .durationMs(durationMs)
                    .build();
        }

        public static <T> FanOutResult<T> failed(String name, String errorMessage, long durationMs) {
            return FanOutResult.<T>builder()
                    .name(name)
                    .success(false)
                    .errorMessage(errorMessage)
                    .durationMs(durationMs)
                    .build();
        }
    }
}
