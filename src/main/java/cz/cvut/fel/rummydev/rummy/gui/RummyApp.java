package cz.cvut.fel.rummydev.rummy.gui;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * JavaFX GUI for Rummy game
 */
public class RummyApp extends Application {

    @Override
    public void start(Stage stage) {
        
        Label label = new Label("Rummy Game");
        Button connectBtn = new Button("Connect");
        

        VBox root = new VBox(10, label, connectBtn);
        Scene scene = new Scene(root, 640, 480);
        
        stage.setTitle("Rummy Game");
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() throws Exception {
    }
}
