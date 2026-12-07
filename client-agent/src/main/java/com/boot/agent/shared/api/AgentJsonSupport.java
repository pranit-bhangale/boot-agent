package com.boot.agent.shared.api;

import tools.jackson.databind.json.JsonMapper;

/**
 * Shared Jackson 3 JSON helper for {@code client-agent}.
 */
public final class AgentJsonSupport {

    private static final JsonMapper MAPPER = JsonMapper.shared();

    private AgentJsonSupport() {
    }

    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    public static String toPrettyJson(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) return "{}";
        try {
            Object tree = MAPPER.readValue(rawJson, Object.class);
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(tree);
        } catch (Exception ex) {
            return rawJson;
        }
    }
}
