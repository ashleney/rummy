package cz.cvut.fel.rummydev.rummy_semproj;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;

public class HelloApplication extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        // Test Jackson inclusion
        ObjectMapper mapper = new ObjectMapper();
        String testJson = "{\"name\": \"Test\", \"value\": 42}";
        try {
            Object obj = mapper.readValue(testJson, Object.class);
            System.out.println("Jackson test successful: " + obj);
        } catch (Exception e) {
            System.err.println("Jackson failed: " + e.getMessage());
        }
        
        FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("hello-view.fxml"));
        Scene scene = new Scene(fxmlLoader.load(), 320, 240);
        stage.setTitle("Hello!");
        stage.setScene(scene);
        stage.show();
    }
}
