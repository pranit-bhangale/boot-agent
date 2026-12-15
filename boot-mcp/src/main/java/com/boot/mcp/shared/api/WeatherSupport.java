package com.boot.mcp.shared.api;

import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Builder;
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared Open-Meteo weather contracts, URL builders, and WMO condition mapping.
 */
public final class WeatherSupport {

    private WeatherSupport() {
    }

    public static String geocodingUrl(WeatherApiProperties props, String city) {
        String encodedCity = URLEncoder.encode(city.trim(), StandardCharsets.UTF_8);
        return appendQuery(props.geocodingBaseUrl(), "name=%s&count=1&language=en&format=json".formatted(encodedCity));
    }

    public static String forecastUrl(WeatherApiProperties props, double latitude, double longitude, int forecastDays) {
        String params = String.format(
                Locale.ROOT,
                "latitude=%.4f&longitude=%.4f&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code"
                        + "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum,weather_code"
                        + "&timezone=auto&forecast_days=%d",
                latitude, longitude, Math.clamp(forecastDays, 1, 7)
        );
        return appendQuery(props.forecastBaseUrl(), params);
    }

    public static WeatherReport buildReport(JsonNode geoRoot, JsonNode forecastRoot, String fallbackCity, String connectorId) {
        JsonNode location = firstGeoResult(geoRoot, connectorId, fallbackCity);
        String resolvedCity = location.path("name").asString(fallbackCity);
        String country = location.path("country").asString("");
        double latitude = location.path("latitude").asDouble();
        double longitude = location.path("longitude").asDouble();
        JsonNode current = forecastRoot.path("current");
        int currentCode = current.path("weather_code").asInt(0);
        return WeatherReport.builder()
                .city(resolvedCity)
                .country(country)
                .latitude(latitude)
                .longitude(longitude)
                .currentTempC(current.path("temperature_2m").asDouble())
                .currentHumidityPct(current.path("relative_humidity_2m").asInt())
                .windSpeedKmh(current.path("wind_speed_10m").asDouble())
                .weatherCode(currentCode)
                .conditionSummary(describeWmoCode(currentCode))
                .dailyForecast(parseDailyForecasts(forecastRoot.path("daily")))
                .source("open-meteo")
                .build();
    }

    public static JsonNode firstGeoResult(JsonNode geoRoot, String connectorId, String city) {
        JsonNode results = geoRoot.path("results");
        if (!results.isArray() || results.isEmpty()) {
            throw new ConnectorException(
                    ErrorCode.VALIDATION_FAILED,
                    connectorId,
                    "City not found in Open-Meteo geocoding: %s".formatted(city)
            );
        }
        return results.get(0);
    }

    public static List<DailyForecast> parseDailyForecasts(JsonNode daily) {
        JsonNode dates = daily.path("time");
        if (!dates.isArray() || dates.isEmpty()) {
            return List.of();
        }
        JsonNode maxTemps = daily.path("temperature_2m_max");
        JsonNode minTemps = daily.path("temperature_2m_min");
        JsonNode precip = daily.path("precipitation_sum");
        JsonNode codes = daily.path("weather_code");
        List<DailyForecast> list = new ArrayList<>(dates.size());
        for (int i = 0; i < dates.size(); i++) {
            int code = codes.path(i).asInt(0);
            list.add(DailyForecast.builder()
                    .date(dates.path(i).asString(""))
                    .maxTempC(maxTemps.path(i).asDouble())
                    .minTempC(minTemps.path(i).asDouble())
                    .precipitationMm(precip.path(i).asDouble())
                    .weatherCode(code)
                    .conditionSummary(describeWmoCode(code))
                    .build());
        }
        return list;
    }

    public static String describeWmoCode(int code) {
        return switch (code) {
            case 0 -> "Clear sky";
            case 1, 2, 3 -> "Partly cloudy";
            case 45, 48 -> "Fog";
            case 51, 53, 55, 56, 57 -> "Drizzle";
            case 61, 63, 65, 66, 67 -> "Rain";
            case 71, 73, 75, 77 -> "Snow";
            case 80, 81, 82 -> "Rain showers";
            case 85, 86 -> "Snow showers";
            case 95, 96, 99 -> "Thunderstorm";
            default -> "WMO code " + code;
        };
    }

    private static String appendQuery(String baseUrl, String query) {
        return baseUrl.contains("?") ? "%s&%s".formatted(baseUrl, query) : "%s?%s".formatted(baseUrl, query);
    }

    @Builder
    public record WeatherQuery(
            @NotBlank @Size(max = 80) String city,
            @Min(1) @Max(7) Integer forecastDays
    ) {
        public WeatherQuery {
            city = city != null ? city.trim() : "";
            forecastDays = forecastDays == null ? 3 : Math.clamp(forecastDays, 1, 7);
        }
    }

    @Builder
    public record WeatherSnapshotQuery(
            @NotBlank @Pattern(regexp = "^[a-zA-Z0-9 ._-]{1,64}$") String city
    ) {
        public WeatherSnapshotQuery {
            city = city != null ? city.trim() : "";
        }
    }

    @Builder
    public record DailyForecast(
            String date,
            double maxTempC,
            double minTempC,
            double precipitationMm,
            int weatherCode,
            String conditionSummary
    ) {
    }

    @Builder
    public record WeatherReport(
            String city,
            String country,
            double latitude,
            double longitude,
            double currentTempC,
            int currentHumidityPct,
            double windSpeedKmh,
            int weatherCode,
            String conditionSummary,
            List<DailyForecast> dailyForecast,
            String source
    ) {
        public WeatherReport {
            dailyForecast = dailyForecast != null ? List.copyOf(dailyForecast) : List.of();
        }
    }

    @Builder
    public record WeatherPromptArgs(
            @NotBlank @Size(max = 80) String city,
            @Size(max = 8) String days
    ) {
        public WeatherPromptArgs {
            city = city != null ? city.trim() : "";
            days = (days == null || days.isBlank()) ? "3" : days.trim();
        }
    }
}
