package com.boot.agent.shared.api;

import tools.jackson.databind.json.JsonMapper;

/**
 * Shared Jackson 3 JSON helper for {@code boot-ai}.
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
}
