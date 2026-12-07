package com.boot.mcp.connector.internal;

import io.micrometer.context.ContextExecutorService;
import io.micrometer.context.ContextSnapshotFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;

import com.boot.mcp.connector.api.ConnectorProperties;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Configures a Java 25 virtual-thread executor that propagates both Spring Security
 * {@code SecurityContext} and Micrometer/OpenTelemetry trace context across {@code CompletableFuture} tasks.
 */
@Configuration
@EnableConfigurationProperties(ConnectorProperties.class)
class VirtualThreadExecutorConfig {

    @Bean(name = "mcpVirtualExecutor", destroyMethod = "close")
    ExecutorService mcpVirtualExecutor() {
        ExecutorService base = Executors.newVirtualThreadPerTaskExecutor();
        ExecutorService securityAware = new DelegatingSecurityContextExecutorService(base);
        return ContextExecutorService.wrap(securityAware, ContextSnapshotFactory.builder().build());
    }
}
