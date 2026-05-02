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

public class HomeView extends VBox {
    private final TextField usernameField;
    private final String initialUsername;
    private final Button createRoomButton;
    private final ListView<LanDiscoveredRoom> discoveredListView;

    private Consumer<LanDiscoveredRoom> onJoinRoom;
    private Consumer<String> onUsernameCommitted;

    /** Creates the home screen with username input, create button, and discovered-room list. */
    public HomeView(ObservableList<LanDiscoveredRoom> discoveredServers, String initialUsername, Runnable onCreateRoom) {
        super(10);
        this.initialUsername = initialUsername;

        Label usernameLabel = new Label("Username");
        usernameField = new TextField(initialUsername);
        usernameField.setOnAction(event -> commitUsername());
        usernameField.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (wasFocused && !isFocused) {
                commitUsername();
            }
        });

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

    /** Returns trimmed username, or the current field contents when empty. */
    public String ensuredUsername() {
        String typed = username();
        if (typed == null) {
            return initialUsername;
        }
        String trimmed = typed.trim();
        if (trimmed.isEmpty()) {
            return initialUsername;
        }
        return trimmed;
    }

    /** Sets callback invoked when username editing is committed. */
    public void setOnUsernameCommitted(Consumer<String> onUsernameCommitted) {
        this.onUsernameCommitted = onUsernameCommitted;
    }

    /** Sets callback invoked when user clicks Join on a discovered room. */
    public void setOnJoinRoom(Consumer<LanDiscoveredRoom> onJoinRoom) {
        this.onJoinRoom = onJoinRoom;
    }

    private void commitUsername() {
        Consumer<String> callback = onUsernameCommitted;
        if (callback != null) {
            callback.accept(ensuredUsername());
        }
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

}
