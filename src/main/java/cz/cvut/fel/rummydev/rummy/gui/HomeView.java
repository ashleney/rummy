package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.net.LanDiscoveredRoom;
import javafx.collections.ObservableList;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;
import java.util.concurrent.ThreadLocalRandom;

public class HomeView extends VBox {
    private final TextField usernameField;
    private final Button createRoomButton;
    private final ListView<LanDiscoveredRoom> discoveredListView;

    private Consumer<LanDiscoveredRoom> onJoinRoom;

    /** Creates the home screen with username input, create button, and discovered-room list. */
    public HomeView(ObservableList<LanDiscoveredRoom> discoveredServers, Runnable onCreateRoom) {
        super(10);

        Label usernameLabel = new Label("Username");
        usernameField = new TextField(generateRandomUsername());

        createRoomButton = new Button("Create New Room");
        createRoomButton.setOnAction(event -> onCreateRoom.run());

        Label discoveredLabel = new Label("Discovered servers");
        discoveredListView = new ListView<>(discoveredServers);
        discoveredListView.setCellFactory(list -> new ServerCell());
        VBox.setVgrow(discoveredListView, Priority.ALWAYS);

        getChildren().addAll(usernameLabel, usernameField, createRoomButton, discoveredLabel, discoveredListView);
        setStyle("-fx-padding: 16;");
    }

    /** Returns currently typed username text. */
    public String username() {
        return usernameField.getText();
    }

    /** Sets username field value. */
    public void setUsername(String username) {
        usernameField.setText(username);
    }

    /** Returns trimmed username, generating and storing one when field is empty. */
    public String ensuredUsername() {
        String typed = username();
        if (typed == null) {
            String generated = generateRandomUsername();
            setUsername(generated);
            return generated;
        }
        String trimmed = typed.trim();
        if (trimmed.isEmpty()) {
            String generated = generateRandomUsername();
            setUsername(generated);
            return generated;
        }
        return trimmed;
    }

    /** Enables or disables the create-room button. */
    public void setCreateRoomEnabled(boolean enabled) {
        createRoomButton.setDisable(!enabled);
    }

    /** Sets callback invoked when user clicks Join on a discovered room. */
    public void setOnJoinRoom(Consumer<LanDiscoveredRoom> onJoinRoom) {
        this.onJoinRoom = onJoinRoom;
    }

    private final class ServerCell extends ListCell<LanDiscoveredRoom> {
        private final Label roomLabel = new Label();
        private final Button joinButton = new Button("Join");
        private final HBox container = new HBox(10, roomLabel, joinButton);

        private ServerCell() {
            HBox.setHgrow(roomLabel, Priority.ALWAYS);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            joinButton.setOnAction(event -> {
                LanDiscoveredRoom room = getItem();
                if (room != null && onJoinRoom != null) {
                    onJoinRoom.accept(room);
                }
            });
        }

        @Override
        protected void updateItem(LanDiscoveredRoom item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }

            roomLabel.setText(item.hostIp() + ":" + item.port() + " (" + item.playerCount() + "/" + item.maxPlayers() + ")");
            setGraphic(container);
        }
    }

    private static String generateRandomUsername() {
        int randomNumber = ThreadLocalRandom.current().nextInt(100000, 1000000);
        return Integer.toString(randomNumber);
    }
}
