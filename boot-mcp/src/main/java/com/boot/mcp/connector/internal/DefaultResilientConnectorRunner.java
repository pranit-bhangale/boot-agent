package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.AsyncFanOutExecutor;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ConnectorProperties;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.shared.api.ConnectorException;
import com.boot.mcp.shared.api.ExecutionMeta;
import com.boot.mcp.shared.api.McpEnvelope;
import io.opentelemetry.api.trace.Span;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Default {@link ResilientConnectorRunner} coordinating distributed Redis rate limits and TTL caching,
 * virtual-thread timeouts, and sanitized error responses.
 */
@Slf4j
@Component
class DefaultResilientConnectorRunner implements ResilientConnectorRunner {

    private final AsyncFanOutExecutor fanOutExecutor;
    private final SlidingWindowRateLimiter rateLimiter;
    private final TtlCache<String, Object> cache;

    DefaultResilientConnectorRunner(
            AsyncFanOutExecutor fanOutExecutor,
            SlidingWindowRateLimiter rateLimiter,
            ConnectorProperties properties,
            ObjectProvider<StringRedisTemplate> redisTemplateProvider
    ) {
        this.fanOutExecutor = fanOutExecutor;
        this.rateLimiter = rateLimiter;
        String store = properties.stateStore() != null ? properties.stateStore().trim() : "redis";
        boolean useRedis = !"memory".equalsIgnoreCase(store);
        StringRedisTemplate redisTemplate = useRedis ? redisTemplateProvider.getIfAvailable() : null;
        if (useRedis && redisTemplate == null) {
            throw new IllegalStateException(
                    "StringRedisTemplate bean is required when boot.mcp.connectors.state-store=redis");
        }
        this.cache = new TtlCache<>(properties.cacheTtl(), properties.cacheMaxEntries(), redisTemplate);
    }

    private static int countOf(Object data) {
        if (data instanceof Collection<?> col) return col.size();
        return 1;
    }

    private static String currentTraceId() {
        Span span = Span.current();
        return span != null && span.getSpanContext().isValid() ? span.getSpanContext().getTraceId() : "";
    }

    @Override
    @SuppressWarnings("unchecked")
    public <REQ, RES> CompletableFuture<McpEnvelope<RES>> run(
            ConnectorMetadata metadata, REQ request, CallerContext caller,
            Function<REQ, String> cacheKeyBuilder, Supplier<RES> action
    ) {
        long startNanos = System.nanoTime();
        String traceId = currentTraceId();
        String rateKey = "%s:%s".formatted(caller.subject(), metadata.id());
        if (!this.rateLimiter.tryAcquire(rateKey)) {
            ExecutionMeta meta = ExecutionMeta.of(traceId, metadata.id(), 0L, false);
            return CompletableFuture.completedFuture(
                    McpEnvelope.error(metadata.id(), """
                            Rate limit exceeded for connector %s\
                            """.formatted(metadata.id()), meta)
            );
        }

        String cacheKey = (metadata.cacheable() && cacheKeyBuilder != null)
                ? "%s:%s:%s".formatted(metadata.id(), caller.tenantId(), cacheKeyBuilder.apply(request))
                : null;

        if (cacheKey != null) {
            Optional<Object> cached = this.cache.get(cacheKey);
            if (cached.isPresent()) {
                RES data = (RES) cached.get();
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                return CompletableFuture.completedFuture(
                        McpEnvelope.success(metadata.id(), countOf(data), data,
                                ExecutionMeta.of(traceId, metadata.id(), elapsed, true))
                );
            }
        }

        return this.fanOutExecutor.supplyAsync(action, metadata.timeout())
                .handle((data, ex) -> {
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                    ExecutionMeta meta = ExecutionMeta.of(traceId, metadata.id(), elapsed, false);
                    if (ex != null) {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        log.warn("[CONNECTOR] [FAILED] id={}, traceId={}, error={}",
                                metadata.id(), traceId, cause.getMessage());
                        String msg = (cause instanceof ConnectorException ce)
                                ? ce.getMessage() : "Connector execution failed or timed out.";
                        return McpEnvelope.error(metadata.id(), msg, meta);
                    }
                    if (data == null) return McpEnvelope.notAvailable(metadata.id(), "No data returned.", meta);
                    if (cacheKey != null) this.cache.put(cacheKey, data);
                    return McpEnvelope.success(metadata.id(), countOf(data), data, meta);
                });
    }
}
