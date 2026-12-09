package com.pandawamotor.desktop;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class PandawaDesktopApplication extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        var view = new FXMLLoader(getClass().getResource("/fxml/connection.fxml"));
        stage.setScene(new Scene(view.load(), 560, 320));
        stage.setMinWidth(420);
        stage.setMinHeight(280);
        stage.setTitle("PANDAWA MOTOR");
        stage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
