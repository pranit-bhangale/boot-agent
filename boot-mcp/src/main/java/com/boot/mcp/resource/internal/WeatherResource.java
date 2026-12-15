package com.boot.mcp.resource.internal;

import com.boot.mcp.connector.api.AbstractResourceConnector;
import com.boot.mcp.connector.api.ConnectorHttpClient;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.resource.api.ResourceAccessEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.shared.api.WeatherApiProperties;
import com.boot.mcp.shared.api.WeatherSupport;
import com.boot.mcp.shared.api.WeatherSupport.WeatherReport;
import com.boot.mcp.shared.api.WeatherSupport.WeatherSnapshotQuery;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Locale;

/**
 * Weather {@code @McpResource} and its {@link AbstractResourceConnector} live together in {@code resource}.
 */
@Component
class WeatherResource extends AbstractResourceConnector<WeatherSnapshotQuery, WeatherReport> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("weather-city-snapshot")
            .name("Live City Weather Snapshot")
            .description("Reads live Open-Meteo weather snapshot for a city via HttpClient.")
            .category("weather")
            .timeout(Duration.ofSeconds(12))
            .cacheable(true)
            .build();

    private final ConnectorHttpClient httpClient;
    private final WeatherApiProperties properties;
    private final ApplicationEventPublisher events;

    WeatherResource(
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

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.RESOURCES_READ + "')")
    @McpResource(
            uri = "boot://weather/cities/{city}",
            name = "weather-city-snapshot",
            title = "Live City Weather Snapshot",
            mimeType = "application/json",
            description = "Fetches live Open-Meteo weather conditions for the specified city via HttpClient."
    )
    ReadResourceResult getCityWeather(String city) {
        WeatherSnapshotQuery query = new WeatherSnapshotQuery(city);
        return readJsonResource("boot://weather/cities/%s".formatted(query.city()), query);
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<WeatherSnapshotQuery> queryType() {
        return WeatherSnapshotQuery.class;
    }

    @Override
    public Class<WeatherReport> responseType() {
        return WeatherReport.class;
    }

    @Override
    protected String cacheKey(WeatherSnapshotQuery query) {
        return query.city().toLowerCase(Locale.ROOT);
    }

    @Override
    protected WeatherReport doFetch(WeatherSnapshotQuery query, CallerContext caller) {
        JsonNode geoRoot = this.httpClient.getJson(
                WeatherSupport.geocodingUrl(this.properties, query.city()),
                METADATA.id(),
                this.properties.requestTimeout()
        );
        JsonNode location = WeatherSupport.firstGeoResult(geoRoot, METADATA.id(), query.city());
        double latitude = location.path("latitude").asDouble();
        double longitude = location.path("longitude").asDouble();
        JsonNode forecastRoot = this.httpClient.getJson(
                WeatherSupport.forecastUrl(this.properties, latitude, longitude, 3),
                METADATA.id(),
                this.properties.requestTimeout()
        );
        return WeatherSupport.buildReport(geoRoot, forecastRoot, query.city(), METADATA.id());
    }

    @Override
    protected void afterResourceRead(
            String uri, CallerContext caller, McpEnvelope<WeatherReport> envelope, long durationMs
    ) {
        this.events.publishEvent(ResourceAccessEvent.of(
                uri, caller.subject(), envelope.status().name(), durationMs
        ));
    }
}
