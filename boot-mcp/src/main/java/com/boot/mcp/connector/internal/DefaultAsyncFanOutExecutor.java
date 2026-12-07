package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.AsyncFanOutExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Default {@link AsyncFanOutExecutor} backed by Java 25 virtual threads with bounded timeouts.
 */
@Slf4j
@Component
class DefaultAsyncFanOutExecutor implements AsyncFanOutExecutor {

    private final ExecutorService virtualExecutor;

    DefaultAsyncFanOutExecutor(@Qualifier("mcpVirtualExecutor") ExecutorService virtualExecutor) {
        this.virtualExecutor = virtualExecutor;
    }

    @Override
    public <T> CompletableFuture<List<FanOutResult<T>>> fanOut(List<NamedTask<T>> tasks, Duration timeout) {
        if (tasks == null || tasks.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        long timeoutMs = timeout != null && !timeout.isNegative() && !timeout.isZero()
                ? timeout.toMillis()
                : 15_000L;

        List<CompletableFuture<FanOutResult<T>>> futures = tasks.stream()
                .map(task -> runNamedTask(task, timeoutMs))
                .toList();

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> futures.stream().map(CompletableFuture::join).toList());
    }

    @Override
    public <T> CompletableFuture<T> supplyAsync(Supplier<T> task, Duration timeout) {
        long timeoutMs = timeout != null && !timeout.isNegative() && !timeout.isZero()
                ? timeout.toMillis()
                : 15_000L;
        return CompletableFuture.supplyAsync(task, this.virtualExecutor)
                .orTimeout(timeoutMs, TimeUnit.MILLISECONDS);
    }

    private <T> CompletableFuture<FanOutResult<T>> runNamedTask(NamedTask<T> task, long timeoutMs) {
        long startNanos = System.nanoTime();
        return CompletableFuture.supplyAsync(task.supplier(), this.virtualExecutor)
                .orTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .handle((value, ex) -> {
                    long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                    if (ex == null) {
                        return FanOutResult.ok(task.name(), value, elapsedMs);
                    }
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    log.warn("[CONNECTOR] [FANOUT-TASK-FAILED] task={}, error={}", task.name(), cause.getMessage());
                    return FanOutResult.failed(task.name(), cause.getMessage(), elapsedMs);
                });
    }
}
