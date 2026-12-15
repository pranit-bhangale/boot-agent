package com.boot.mcp.connector.internal;

import com.boot.mcp.connector.api.ConnectorHttpClient;
import com.boot.mcp.shared.api.ConnectorException;
import com.boot.mcp.shared.api.ConnectorException.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectorHttpClientTests {

    private static HttpServer server;
    private static String baseUrl;
    private static final AtomicReference<String> LAST_HEADER = new AtomicReference<>();

    record SamplePayload(String message, int value) {
    }

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/echo", exchange -> {
            LAST_HEADER.set(exchange.getRequestHeaders().getFirst("X-Custom-Test"));
            String reqMethod = exchange.getRequestMethod();
            String reqBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String json = """
                    {"method":"%s","echo":%s}
                    """.formatted(reqMethod, reqBody.isBlank() ? "null" : reqBody);
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.createContext("/fail", exchange -> {
            byte[] bytes = "{\"error\":\"bad\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(502, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void supportsGetPostPutPatchAndDeleteViaRestClient() {
        ConnectorHttpClient client = new DefaultConnectorHttpClient(new SimpleObjectProvider<>(RestClient.builder()));

        JsonNode getRes = client.getJson(baseUrl + "/echo", Map.of("X-Custom-Test", "abc-123"), "test-conn", Duration.ofSeconds(5));
        assertThat(getRes.path("method").asString()).isEqualTo("GET");
        assertThat(LAST_HEADER.get()).isEqualTo("abc-123");

        JsonNode postRes = client.postJson(baseUrl + "/echo", new SamplePayload("created", 1), "test-conn", Duration.ofSeconds(5));
        assertThat(postRes.path("method").asString()).isEqualTo("POST");
        assertThat(postRes.path("echo").path("message").asString()).isEqualTo("created");

        JsonNode putRes = client.putJson(baseUrl + "/echo", new SamplePayload("replaced", 2), "test-conn", Duration.ofSeconds(5));
        assertThat(putRes.path("method").asString()).isEqualTo("PUT");
        assertThat(putRes.path("echo").path("value").asInt()).isEqualTo(2);

        JsonNode patchRes = client.patchJson(baseUrl + "/echo", new SamplePayload("patched", 3), "test-conn", Duration.ofSeconds(5));
        assertThat(patchRes.path("method").asString()).isEqualTo("PATCH");
        assertThat(patchRes.path("echo").path("message").asString()).isEqualTo("patched");

        JsonNode deleteRes = client.deleteJson(baseUrl + "/echo", "test-conn", Duration.ofSeconds(5));
        assertThat(deleteRes.path("method").asString()).isEqualTo("DELETE");
    }

    @Test
    void mapsNon2xxUpstreamResponsesToConnectorException() {
        ConnectorHttpClient client = new DefaultConnectorHttpClient(new SimpleObjectProvider<>(RestClient.builder()));

        assertThatThrownBy(() -> client.getJson(baseUrl + "/fail", "test-conn", Duration.ofSeconds(5)))
                .isInstanceOf(ConnectorException.class)
                .satisfies(ex -> assertThat(((ConnectorException) ex).getErrorCode()).isEqualTo(ErrorCode.UPSTREAM_FAILURE));
    }

    private static final class SimpleObjectProvider<T> implements org.springframework.beans.factory.ObjectProvider<T> {
        private final T instance;

        private SimpleObjectProvider(T instance) {
            this.instance = instance;
        }

        @Override
        public T getObject(Object... args) {
            return this.instance;
        }

        @Override
        public T getIfAvailable() {
            return this.instance;
        }

        @Override
        public T getIfUnique() {
            return this.instance;
        }

        @Override
        public T getObject() {
            return this.instance;
        }
    }
}
