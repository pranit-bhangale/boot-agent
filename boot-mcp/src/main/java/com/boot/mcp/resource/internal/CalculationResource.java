package com.boot.mcp.resource.internal;

import com.boot.mcp.connector.api.AbstractResourceConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.connector.api.ResilientConnectorRunner;
import com.boot.mcp.resource.api.ResourceAccessEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.CalculationSupport;
import com.boot.mcp.shared.api.CalculationSupport.CalculationCatalog;
import com.boot.mcp.shared.api.CalculationSupport.CalculationCatalogQuery;
import com.boot.mcp.shared.api.McpEnvelope;
import com.boot.mcp.shared.api.McpScopes;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Calculation {@code @McpResource} and its {@link AbstractResourceConnector} live together in {@code resource},
 * exposing supported math operators/functions/constants and recent calculations.
 */
@Component
class CalculationResource extends AbstractResourceConnector<CalculationCatalogQuery, CalculationCatalog> {

    private static final String RESOURCE_URI = "boot://calculation/formulas";

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("calculation-formulas")
            .name("Supported Calculation Formulas & History")
            .description("Returns supported arithmetic operators, math functions, constants, and recent calculations.")
            .category("calculation")
            .timeout(Duration.ofSeconds(5))
            .cacheable(false)
            .build();

    private final ApplicationEventPublisher events;

    CalculationResource(
            ResilientConnectorRunner runner,
            CallerContextResolver callerResolver,
            Validator validator,
            ApplicationEventPublisher events
    ) {
        super(runner, callerResolver, validator);
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.RESOURCES_READ + "')")
    @McpResource(
            uri = RESOURCE_URI,
            name = "calculation-formulas",
            title = "Supported Calculation Formulas & History",
            mimeType = "application/json",
            description = "Returns supported arithmetic operators, math functions, constants, and recent calculation entries."
    )
    ReadResourceResult getCalculationFormulas() {
        return readJsonResource(RESOURCE_URI, new CalculationCatalogQuery(null));
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<CalculationCatalogQuery> queryType() {
        return CalculationCatalogQuery.class;
    }

    @Override
    public Class<CalculationCatalog> responseType() {
        return CalculationCatalog.class;
    }

    @Override
    protected CalculationCatalog doFetch(CalculationCatalogQuery query, CallerContext caller) {
        return CalculationSupport.catalogSnapshot();
    }

    @Override
    protected void afterResourceRead(
            String uri, CallerContext caller, McpEnvelope<CalculationCatalog> envelope, long durationMs
    ) {
        this.events.publishEvent(ResourceAccessEvent.of(
                uri, caller.subject(), envelope.status().name(), durationMs
        ));
    }
}
