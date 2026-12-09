package com.pandawamotor.desktop;

import com.pandawamotor.desktop.runtime.PortableServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import javafx.application.Application;

public final class PandawaLauncher {
    private PandawaLauncher() {}

    static Path appDirectory() throws Exception {
        return Path.of(PandawaLauncher.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && "--check-portable".equals(args[0])) {
            try (var portable = new PortableServer(appDirectory())) {
                var connection = portable.start(System.out::println);
                var request = HttpRequest.newBuilder(URI.create(connection.url()+"/api/auth/state")).GET().build();
                String state = HttpClient.newHttpClient().send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body();
                if (!state.contains("\"setupRequired\":true") || !state.contains("\"setupEnabled\":true")) {
                    throw new IllegalStateException("Paket Windows tidak mengaktifkan pembuatan akun pertama.");
                }
                if (Boolean.parseBoolean(System.getenv("PANDAWA_DEMO_DATA"))) {
                    checkDemo(connection);
                }
                System.out.println("MySQL lokal, migrasi, backend, dan aktivasi akun administrator siap.");
            }
            return;
        }
        Application.launch(PandawaDesktopApplication.class,args);
    }

    private static void checkDemo(PortableServer.Connection connection) throws Exception {
        var json = new ObjectMapper();
        var http = HttpClient.newHttpClient();
        String password = UUID.randomUUID().toString();
        var data = json.writeValueAsString(Map.of("username","demo.check","password",password,"setupKey",connection.key()));
        var setup = HttpRequest.newBuilder(URI.create(connection.url()+"/api/auth/setup"))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(data)).build();
        var result = http.send(setup,HttpResponse.BodyHandlers.ofString());
        if (result.statusCode()!=200) {
            throw new IllegalStateException("Setup akun DEMO gagal: HTTP " + result.statusCode());
        }
        String token = json.readTree(result.body()).path("token").asText();
        var products = HttpRequest.newBuilder(URI.create(connection.url()+"/api/data/products"))
            .header("Authorization","Bearer " + token).GET().build();
        var sample = http.send(products,HttpResponse.BodyHandlers.ofString());
        if (sample.statusCode()!=200 || json.readTree(sample.body()).size()<3) {
            throw new IllegalStateException("Data latihan belum terisi.");
        }
        System.out.println("Akun dan katalog DEMO terverifikasi pada database terpisah.");
    }
}
