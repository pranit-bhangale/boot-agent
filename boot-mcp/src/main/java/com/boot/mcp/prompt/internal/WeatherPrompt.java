package com.boot.mcp.prompt.internal;

import com.boot.mcp.connector.api.AbstractPromptConnector;
import com.boot.mcp.connector.api.ConnectorMetadata;
import com.boot.mcp.prompt.api.PromptRenderEvent;
import com.boot.mcp.security.api.CallerContext;
import com.boot.mcp.security.api.CallerContextResolver;
import com.boot.mcp.shared.api.McpScopes;
import com.boot.mcp.shared.api.WeatherSupport.WeatherPromptArgs;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import jakarta.validation.Validator;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * Weather {@code @McpPrompt} and its {@link AbstractPromptConnector} live together in {@code prompt}.
 */
@Component
class WeatherPrompt extends AbstractPromptConnector<WeatherPromptArgs> {

    private static final ConnectorMetadata METADATA = ConnectorMetadata.builder()
            .id("weather-brief")
            .name("Live Weather Briefing")
            .description("Guides the agent to fetch live Open-Meteo weather data and summarize conditions.")
            .category("weather")
            .cacheable(false)
            .build();

    private final ApplicationEventPublisher events;

    WeatherPrompt(
            CallerContextResolver callerResolver,
            Validator validator,
            ApplicationEventPublisher events
    ) {
        super(callerResolver, validator);
        this.events = events;
    }

    @PreAuthorize("hasRole('AGENT_CLIENT') and hasAuthority('" + McpScopes.PROMPTS_READ + "')")
    @McpPrompt(
            name = "weather-brief",
            title = "Live Weather Briefing",
            description = "Guides the agent to fetch live weather data via Open-Meteo and summarize conditions."
    )
    GetPromptResult weatherBriefPrompt(
            @McpArg(
                    name = "city",
                    title = "City",
                    description = "Target city name (e.g. Bengaluru, London, Tokyo)",
                    required = true
            ) String city,
            @McpArg(
                    name = "days",
                    title = "Forecast Days",
                    description = "Optional forecast window (1-7 days, default 3)",
                    required = false
            ) String days
    ) {
        return renderPrompt("weather-brief", new WeatherPromptArgs(city, days));
    }

    @Override
    public ConnectorMetadata metadata() {
        return METADATA;
    }

    @Override
    public Class<WeatherPromptArgs> argumentType() {
        return WeatherPromptArgs.class;
    }

    @Override
    protected RenderedPrompt doRender(WeatherPromptArgs args, CallerContext caller) {
        String text = """
                Fetch the live weather forecast for city='%s' (forecastDays=%s) using the `weather-forecast` tool \
                (or read resource boot://weather/cities/%s). Summarize current temperature, humidity, wind speed, \
                weather conditions, and the multi-day outlook clearly.\
                """.formatted(args.city(), args.days(), args.city());
        return new RenderedPrompt("Live Open-Meteo weather brief", text);
    }

    @Override
    protected void afterPromptRender(String promptName, CallerContext caller) {
        this.events.publishEvent(PromptRenderEvent.of(promptName, caller.subject()));
    }
}
