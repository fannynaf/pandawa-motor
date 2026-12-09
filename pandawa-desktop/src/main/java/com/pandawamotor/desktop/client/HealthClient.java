package com.pandawamotor.desktop.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

public final class HealthClient {
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build();
    private final ObjectMapper json = new ObjectMapper();

    public CompletableFuture<Boolean> isHealthy(String baseUrl) {
        try {
            var uri = URI.create(baseUrl.replaceFirst("/+$", "") + "/actuator/health");
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build();
            return http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(this::reportsUp);
        } catch (IllegalArgumentException error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    private boolean reportsUp(HttpResponse<String> response) {
        if (response.statusCode() != 200) {
            return false;
        }
        try {
            return "UP".equals(json.readTree(response.body()).path("status").asText());
        } catch (JsonProcessingException error) {
            return false;
        }
    }
}
