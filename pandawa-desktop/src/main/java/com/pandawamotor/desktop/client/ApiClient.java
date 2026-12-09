package com.pandawamotor.desktop.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class ApiClient {
    public static final class Problem extends RuntimeException {
        private final int status;

        Problem(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper json = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final String base;
    private volatile String token;

    public ApiClient(String base) {
        this.base = base.replaceFirst("/+$", "");
    }

    public void token(String token) {
        this.token = token;
    }

    public CompletableFuture<JsonNode> get(String path) {
        return send(path, null);
    }

    public CompletableFuture<JsonNode> data(String view, String query, int page, Long id) {
        String suffix = id == null ? "" : "&id=" + id;
        return get("/api/data/" + view + "?q=" + encode(query) + "&page=" + page + suffix);
    }

    public CompletableFuture<JsonNode> post(String path, Map<String, ?> values) {
        return send(path, values);
    }

    public CompletableFuture<JsonNode> action(String action, Map<String, Object> fields) {
        var body = new HashMap<>(fields);
        body.put("requestId", UUID.randomUUID().toString());
        String path = "/api/actions/" + action;
        return send(path, body).exceptionallyCompose(error -> {
            if (cause(error) instanceof IOException) {
                return send(path, body);
            }
            return CompletableFuture.failedFuture(error);
        });
    }

    public CompletableFuture<byte[]> image(String id) {
        if (!id.matches("[a-f0-9-]{36}")) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Foto tidak tersedia."));
        }
        return http.sendAsync(request("/api/media/" + id).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
            .thenApply(response -> {
                if (response.statusCode() != 200) {
                    throw new Problem(response.statusCode(), "Foto tidak dapat dibuka.");
                }
                return response.body();
            });
    }

    private CompletableFuture<JsonNode> send(String path, Map<String, ?> body) {
        try {
            var builder = request(path).header("Accept", "application/json");
            if (body == null) {
                builder.GET();
            } else {
                builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            }
            return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
                try {
                    JsonNode payload = response.body().isBlank() ? json.createObjectNode() : json.readTree(response.body());
                    if (response.statusCode() >= 400) {
                        throw new Problem(response.statusCode(),
                            payload.path("message").asText("Permintaan gagal (HTTP " + response.statusCode() + ")."));
                    }
                    return payload;
                } catch (IOException error) {
                    throw new CompletionException(error);
                }
            });
        } catch (IllegalArgumentException | IOException error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    private HttpRequest.Builder request(String path) {
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(20));
        String current = token;
        if (current != null) {
            request.header("Authorization", "Bearer " + current);
        }
        return request;
    }

    public static Throwable cause(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? cause(error.getCause()) : error;
    }

    public static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
