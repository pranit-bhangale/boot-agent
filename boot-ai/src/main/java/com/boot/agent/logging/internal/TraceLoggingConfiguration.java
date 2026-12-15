package com.boot.agent.logging.internal;

import com.boot.agent.logging.api.LoggingProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * Enables AspectJ proxy weaving and binds {@link LoggingProperties} for the {@code logging} module.
 */
@Configuration
@EnableAspectJAutoProxy
@EnableConfigurationProperties(LoggingProperties.class)
class TraceLoggingConfiguration {
}
