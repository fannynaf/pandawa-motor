package com.pandawamotor.desktop.controller;

import com.pandawamotor.desktop.client.HealthClient;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

public final class ConnectionController {
    private final HealthClient client = new HealthClient();
    private final String baseUrl = System.getenv().getOrDefault("PANDAWA_API_URL", "http://127.0.0.1:8080");

    @FXML private Label status;
    @FXML private Button checkButton;

    @FXML
    private void initialize() {
        checkConnection();
    }

    @FXML
    private void checkConnection() {
        checkButton.setDisable(true);
        status.setText("Memeriksa koneksi…");
        client.isHealthy(baseUrl).whenComplete((healthy, failure) -> Platform.runLater(() -> {
            if (failure != null) {
                status.setText("Backend tidak dapat dihubungi. Periksa alamat dan jalankan backend.");
            } else if (healthy) {
                status.setText("Terhubung ke backend dan MySQL.");
            } else {
                status.setText("Backend merespons, tetapi belum siap.");
            }
            checkButton.setDisable(false);
        }));
    }
}
