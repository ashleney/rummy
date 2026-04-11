package cz.cvut.fel.rummydev.rummy.gui;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.util.concurrent.ThreadLocalRandom;


public class RummyApp extends Application {
    private Stage primaryStage;
    private Scene homeScene;
    private Scene roomScene;
    private Scene gameScene;
    private HomeView homeView;
    private RoomView roomView;
    private GameView gameView;
    private RummyGameModel gameModel;

    @Override
    /** Initializes scenes, binds model callbacks, and starts discovery on app launch. */
    public void start(Stage stage) {
        primaryStage = stage;
        gameModel = new RummyGameModel();

        homeView = new HomeView(gameModel.getDiscoveredServersObservable(), generateRandomUsername(), 
                () -> {
                    String username = homeView.ensuredUsername(RummyApp::generateRandomUsername);
                    gameModel.createNewRoom(username);
                });
        homeView.setOnJoinRoom(room -> {
            String username = homeView.ensuredUsername(RummyApp::generateRandomUsername);
            gameModel.joinDiscoveredRoom(room, username);
        });

        roomView = new RoomView();
        roomView.setOnApplyPreset(variant -> gameModel.applyPreset(variant));
        roomView.setOnApplyRules(settings -> gameModel.applyRules(settings));
        roomView.setOnReady(() -> gameModel.requestStartGame());

        gameView = new GameView();
        gameView.setOnDrawPileClicked(unused -> gameModel.drawFromDeck());
        gameView.setOnDiscardPileClicked(unused -> gameModel.drawFromDiscard());
        gameView.setOnDiscardSelected(card -> gameModel.discardCard(card));
        gameView.setOnMeldSelected(cards -> gameModel.meldCards(cards));
        gameView.setOnAddToMeld((meldId, card) -> gameModel.addToMeld(meldId, card));
        gameView.setOnChatSend(message -> gameModel.sendChat(message));
        gameView.bindChatMessages(gameModel.getChatMessagesObservable());

        homeScene = new Scene(homeView, 520, 380);
        roomScene = new Scene(roomView);
        gameScene = new Scene(gameView);

        stage.setTitle("Rummy Game");
        stage.setScene(homeScene);
        stage.show();

        gameModel.startDiscovery();
        log("Started application");

        // Listen to room updates and switch to room scene
        gameModel.lastAnnouncedRoomProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                refreshRoomUi();
                if (primaryStage.getScene() != gameScene) {
                    primaryStage.setScene(roomScene);
                }
            }
        });

        // Listen to game state changes and switch scenes
        gameModel.currentStateProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null && newVal.roundStarted()) {
                if (primaryStage.getScene() != gameScene) {
                    primaryStage.setScene(gameScene);
                }
            }
            refreshGameUi(newVal);
        });
    }

    private void refreshRoomUi() {
        String username = gameModel.getCurrentUsername();
        String endpoint = gameModel.currentRoomEndpointProperty().get();
        if (gameModel.lastAnnouncedRoomProperty().get() != null) {
            roomView.renderRoom(gameModel.lastAnnouncedRoomProperty().get(), endpoint, username, gameModel);
        }
        Platform.runLater(primaryStage::sizeToScene);
    }

    private void refreshGameUi(cz.cvut.fel.rummydev.rummy.core.State state) {
        if (state == null) {
            return;
        }
        String username = gameModel.getCurrentUsername();
        gameView.setHeader("Game (" + username + ")");
        gameView.refreshFromState(state, username);
        Platform.runLater(primaryStage::sizeToScene);
    }

    private static String generateRandomUsername() {
        int randomNumber = ThreadLocalRandom.current().nextInt(100000, 1000000);
        return Integer.toString(randomNumber);
    }

    private void log(String message) {
        System.out.println("[RummyApp] " + message);
    }

    @Override
    /** Stops model services and delegates shutdown to JavaFX Application. */
    public void stop() throws Exception {
        gameModel.stop();
        super.stop();
    }
}
