package com.pandawamotor.desktop;

import com.pandawamotor.desktop.runtime.PortableServer;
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
                System.out.println("MySQL lokal, migrasi, backend, dan aktivasi akun administrator siap.");
            }
            return;
        }
        Application.launch(PandawaDesktopApplication.class,args);
    }
}
