package com.boot.mcp.tool.internal;

import com.boot.mcp.connector.api.AbstractToolConnector;
import com.boot.mcp.connector.api.ConnectorHttpClient;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.shared.api.WeatherApiProperties;
import com.boot.mcp.shared.api.WeatherSupport;
import com.boot.mcp.shared.api.WeatherSupport.WeatherQuery;
import com.boot.mcp.shared.api.WeatherSupport.WeatherReport;
import com.boot.mcp.tool.api.ToolExecutionEvent;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.Locale;

/**
 * Weather {@code @McpTool} and its {@link AbstractToolConnector} live together in {@code tool},
 * fetching live Open-Meteo conditions and multi-day forecasts via {@link ConnectorHttpClient}.
 */
@Component
class WeatherTool extends AbstractToolConnector<WeatherQuery, WeatherReport> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("weather-forecast")
            .name("Open-Meteo Weather Forecast")
            .description("Fetches live current conditions and multi-day forecast via HttpClient from Open-Meteo.")
            .category("weather")
            .cacheable(true)
            .build();

    private final ConnectorHttpClient httpClient;
    private final WeatherApiProperties properties;
    private final ApplicationEventPublisher events;

    WeatherTool(
            ResilientConnectorRunner runner,
            CallerContextResolver callerResolver,
            Validator validator,
            ConnectorHttpClient httpClient,
            WeatherApiProperties properties,
            ApplicationEventPublisher events
    ) {
        super(runner, callerResolver, validator);
        this.httpClient = httpClient;
        this.properties = properties;
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.TOOLS_READ + "')")
    @McpTool(
            name = "weather-forecast",
            title = "Open-Meteo Weather Forecast",
            description = "Fetches live current weather and multi-day forecast for a city using the Open-Meteo HTTP API.",
            annotations = @McpAnnotations(
                    title = "Open-Meteo Weather Forecast",
                    readOnlyHint = true,
                    destructiveHint = false,
                    idempotentHint = true,
                    openWorldHint = true
            )
    )
    String weatherForecast(
            @McpToolParam(description = "City name (e.g. Bengaluru, London, Tokyo, New York)", required = true)
            String city,
            @McpToolParam(description = "Number of forecast days (1 to 7, default 3)", required = false)
            Integer forecastDays
    ) {
        return invokeTool("weather-forecast", new WeatherQuery(city, forecastDays));
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<WeatherQuery> requestType() {
        return WeatherQuery.class;
    }

    @Override
    public Class<WeatherReport> responseType() {
        return WeatherReport.class;
    }

    @Override
    protected String cacheKey(WeatherQuery request) {
        return "%s:%d".formatted(request.city().toLowerCase(Locale.ROOT), request.forecastDays());
    }

    @Override
    protected WeatherReport doExecute(WeatherQuery request, CallerContext caller) {
        JsonNode geoRoot = this.httpClient.getJson(
                WeatherSupport.geocodingUrl(this.properties, request.city()),
                METADATA.id(),
                this.properties.requestTimeout()
        );
        JsonNode location = WeatherSupport.firstGeoResult(geoRoot, METADATA.id(), request.city());
        double latitude = location.path("latitude").asDouble();
        double longitude = location.path("longitude").asDouble();
        JsonNode forecastRoot = this.httpClient.getJson(
                WeatherSupport.forecastUrl(this.properties, latitude, longitude, request.forecastDays()),
                METADATA.id(),
                this.properties.requestTimeout()
        );
        return WeatherSupport.buildReport(geoRoot, forecastRoot, request.city(), METADATA.id());
    }

    @Override
    protected void afterToolExecution(
            String toolName, String connectorId, CallerContext caller,
            McpEnvelope<WeatherReport> envelope, long durationMs
    ) {
        this.events.publishEvent(ToolExecutionEvent.of(
                toolName, connectorId, caller.subject(), envelope.status().name(), durationMs
        ));
    }
}
