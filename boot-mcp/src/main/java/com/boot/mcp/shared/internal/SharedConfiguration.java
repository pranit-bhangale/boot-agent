package com.boot.mcp.shared.internal;

import com.boot.mcp.shared.api.WeatherApiProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Registers shared configuration properties for {@code boot-mcp}.
 */
@Configuration
@EnableConfigurationProperties(WeatherApiProperties.class)
class SharedConfiguration {
}
