package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorHttpClient;
import com.boot.mcp.shared.api.ConnectorException;
import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import com.boot.mcp.shared.api.JsonSupport;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure Spring {@link RestClient}-backed {@link ConnectorHttpClient} with bounded read timeouts
 * per cached client instance and standardized {@link ConnectorException} error mapping.
 */
@Component
class DefaultConnectorHttpClient implements ConnectorHttpClient {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);
    private static final int MAX_CACHED_CLIENTS = 32;

    private final RestClient.Builder baseBuilder;
    private final Map<Duration, RestClient> clientsByTimeout = new ConcurrentHashMap<>();

    DefaultConnectorHttpClient(ObjectProvider<RestClient.Builder> builderProvider) {
        this.baseBuilder = builderProvider.getIfAvailable(RestClient::builder);
    }

    @Override
    public <REQ, RES> RES exchange(
            HttpMethod method,
            String url,
            REQ body,
            Class<RES> responseType,
            Map<String, String> headers,
            String connectorId,
            Duration timeout
    ) {
        if (method == null || url == null || url.isBlank()) {
            throw new ConnectorException(ErrorCode.VALIDATION_FAILED, connectorId, "HTTP method and URL are required.");
        }
        RestClient client = clientForTimeout(resolveTimeout(timeout));
        RestClient.RequestBodySpec spec = client.method(method)
                .uri(URI.create(url))
                .accept(MediaType.APPLICATION_JSON);

        if (headers != null && !headers.isEmpty()) {
            headers.forEach((k, v) -> {
                if (k != null && !k.isBlank() && v != null) {
                    spec.header(k, v);
                }
            });
        }

        if (body != null) {
            String serializedBody = body instanceof String str ? str : JsonSupport.toJson(body);
            spec.contentType(MediaType.APPLICATION_JSON).body(serializedBody);
        }

        try {
            String rawBody = spec.retrieve().body(String.class);
            return deserialize(rawBody, responseType, connectorId);
        } catch (RestClientResponseException ex) {
            throw new ConnectorException(
                    ErrorCode.UPSTREAM_FAILURE,
                    connectorId,
                    "Upstream API returned HTTP %d".formatted(ex.getStatusCode().value()),
                    ex
            );
        } catch (RestClientException ex) {
            throw new ConnectorException(
                    ErrorCode.UPSTREAM_FAILURE,
                    connectorId,
                    "Failed calling external HTTP API.",
                    ex
            );
        }
    }

    private RestClient clientForTimeout(Duration timeout) {
        RestClient existing = this.clientsByTimeout.get(timeout);
        if (existing != null) {
            return existing;
        }
        RestClient created = buildClient(timeout);
        if (this.clientsByTimeout.size() < MAX_CACHED_CLIENTS) {
            RestClient raced = this.clientsByTimeout.putIfAbsent(timeout, created);
            return raced != null ? raced : created;
        }
        return created;
    }

    private RestClient buildClient(Duration timeout) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
        requestFactory.setReadTimeout(timeout);
        return this.baseBuilder.clone()
                .requestFactory(requestFactory)
                .build();
    }

    private static Duration resolveTimeout(Duration timeout) {
        return (timeout == null || timeout.isNegative() || timeout.isZero()) ? DEFAULT_TIMEOUT : timeout;
    }

    @SuppressWarnings("unchecked")
    private static <RES> RES deserialize(String rawBody, Class<RES> responseType, String connectorId) {
        if (responseType == null || responseType == Void.class) {
            return null;
        }
        String effective = rawBody != null ? rawBody : "";
        if (responseType == String.class) {
            return (RES) effective;
        }
        if (effective.isBlank()) {
            return null;
        }
        try {
            if (JsonNode.class.isAssignableFrom(responseType)) {
                return (RES) JsonSupport.mapper().readTree(effective);
            }
            return JsonSupport.mapper().readValue(effective, responseType);
        } catch (JacksonException ex) {
            throw new ConnectorException(
                    ErrorCode.UPSTREAM_FAILURE,
                    connectorId,
                    "Failed to parse external HTTP JSON response.",
                    ex
            );
        }
    }
}
