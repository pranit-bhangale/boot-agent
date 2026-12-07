package com.boot.mcp.shared.api;

import tools.jackson.databind.json.JsonMapper;

/**
 * Thread-safe JSON serialization helper backed by Spring Boot 4's Jackson 3 {@link JsonMapper}.
 */
public final class JsonSupport {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private JsonSupport() {
    }

    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "{\"status\":\"ERROR\",\"message\":\"Failed to serialize response payload.\"}";
        }
    }

    public static JsonMapper mapper() {
        return MAPPER;
    }
}
