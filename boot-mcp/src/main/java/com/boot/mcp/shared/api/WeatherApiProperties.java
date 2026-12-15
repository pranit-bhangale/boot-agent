package com.boot.mcp.shared.api;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Configuration properties for the {@code HttpClient}-backed Open-Meteo weather endpoints.
 */
@Builder
@Validated
@ConfigurationProperties(prefix = "boot.mcp.weather")
public record WeatherApiProperties(
        @NotBlank @DefaultValue("https://geocoding-api.open-meteo.com/v1/search") String geocodingBaseUrl,
        @NotBlank @DefaultValue("https://api.open-meteo.com/v1/forecast") String forecastBaseUrl,
        @DefaultValue("10s") Duration requestTimeout
) {
    public WeatherApiProperties {
        if (requestTimeout == null || requestTimeout.isNegative() || requestTimeout.isZero()) {
            requestTimeout = Duration.ofSeconds(10);
        }
    }
}
