package com.pandawamotor.desktop;

import com.pandawamotor.desktop.client.ApiClient;
import com.pandawamotor.desktop.runtime.PortableServer;
import com.pandawamotor.desktop.ui.Workbench;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class PandawaDesktopApplication extends Application {
    private PortableServer portable;

    @Override
    public void start(Stage stage) throws Exception {
        if (!Boolean.getBoolean("pandawa.portable")) {
            String address = System.getenv().getOrDefault("PANDAWA_API_URL","http://127.0.0.1:8080");
            new Workbench(stage,new ApiClient(address),null).start();
            return;
        }
        portable = new PortableServer(PandawaLauncher.appDirectory());
        var caption = new Label("PANDAWA MOTOR");
        caption.getStyleClass().add("page-title");
        var status = new Label("Memulai sistem bengkel…");
        status.setWrapText(true);
        status.setMaxWidth(500);
        var spinner = new ProgressIndicator();
        spinner.setPrefSize(32,32);
        var content = new VBox(16,caption,spinner,status);
        content.setAlignment(Pos.CENTER);
        content.getStyleClass().add("page");
        var scene = new Scene(content,560,310);
        scene.getStylesheets().add(getClass().getResource("/css/workbench.css").toExternalForm());
        stage.setTitle("PANDAWA MOTOR");
        stage.setScene(scene);
        stage.show();
        CompletableFuture.supplyAsync(() -> {
            try {
                return portable.start(update -> Platform.runLater(() -> status.setText(update)));
            } catch (Exception error) {
                portable.close();
                throw new CompletionException(error);
            }
        }).whenComplete((connection,error) -> Platform.runLater(() -> {
            if (error == null) {
                System.setProperty("pandawa.bootstrap",connection.key());
                new Workbench(stage,new ApiClient(connection.url()),portable).start();
            } else {
                spinner.setVisible(false);
                status.setText(ApiClient.cause(error).getMessage() + "\n\nLog berada di " + portable.logs());
            }
        }));
    }

    @Override
    public void stop() {
        if (portable != null) {
            portable.close();
        }
    }
}
