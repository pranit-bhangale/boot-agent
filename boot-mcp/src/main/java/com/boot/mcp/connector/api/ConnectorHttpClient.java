package com.boot.mcp.connector.api;

import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.Map;

/**
 * Generic HTTP/JSON client abstraction powered by Spring {@link org.springframework.web.client.RestClient}
 * supporting {@code GET}, {@code POST}, {@code PUT}, {@code PATCH}, and {@code DELETE} operations with
 * bounded timeouts and standardized {@link com.boot.mcp.shared.api.ConnectorException} error mapping.
 */
public interface ConnectorHttpClient {

    <REQ, RES> RES exchange(
            HttpMethod method,
            String url,
            REQ body,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    );

    default <RES> RES get(String url, Class<RES> responseType, String connectorId, Duration timeout) {
        return exchange(HttpMethod.GET, url, null, responseType, Map.of(), connectorId, timeout);
    }

    default <RES> RES get(
            String url,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        return exchange(HttpMethod.GET, url, null, responseType, headers, connectorId, timeout);
    }

    default JsonNode getJson(String url, String connectorId, Duration timeout) {
        return get(url, JsonNode.class, connectorId, timeout);
    }

    default JsonNode getJson(String url, Map<String, String> headers, String connectorId, Duration timeout) {
        return get(url, JsonNode.class, headers, connectorId, timeout);
    }

    default <REQ, RES> RES post(String url, REQ body, Class<RES> responseType, String connectorId, Duration timeout) {
        return exchange(HttpMethod.POST, url, body, responseType, Map.of(), connectorId, timeout);
    }

    default <REQ, RES> RES post(
            String url,
            REQ body,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        return exchange(HttpMethod.POST, url, body, responseType, headers, connectorId, timeout);
    }

    default <REQ> JsonNode postJson(String url, REQ body, String connectorId, Duration timeout) {
        return post(url, body, JsonNode.class, connectorId, timeout);
    }

    default <REQ, RES> RES put(String url, REQ body, Class<RES> responseType, String connectorId, Duration timeout) {
        return exchange(HttpMethod.PUT, url, body, responseType, Map.of(), connectorId, timeout);
    }

    default <REQ, RES> RES put(
            String url,
            REQ body,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        return exchange(HttpMethod.PUT, url, body, responseType, headers, connectorId, timeout);
    }

    default <REQ> JsonNode putJson(String url, REQ body, String connectorId, Duration timeout) {
        return put(url, body, JsonNode.class, connectorId, timeout);
    }

    default <REQ, RES> RES patch(String url, REQ body, Class<RES> responseType, String connectorId, Duration timeout) {
        return exchange(HttpMethod.PATCH, url, body, responseType, Map.of(), connectorId, timeout);
    }

    default <REQ, RES> RES patch(
            String url,
            REQ body,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        return exchange(HttpMethod.PATCH, url, body, responseType, headers, connectorId, timeout);
    }

    default <REQ> JsonNode patchJson(String url, REQ body, String connectorId, Duration timeout) {
        return patch(url, body, JsonNode.class, connectorId, timeout);
    }

    default <RES> RES delete(String url, Class<RES> responseType, String connectorId, Duration timeout) {
        return exchange(HttpMethod.DELETE, url, null, responseType, Map.of(), connectorId, timeout);
    }

    default <RES> RES delete(
            String url,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        return exchange(HttpMethod.DELETE, url, null, responseType, headers, connectorId, timeout);
    }

    default JsonNode deleteJson(String url, String connectorId, Duration timeout) {
        return delete(url, JsonNode.class, connectorId, timeout);
    }
}
