package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;


public class RummyApp extends Application {
    private Stage primaryStage;
    private Scene homeScene;
    private Scene roomScene;
    private Scene gameScene;
    private HomeView homeView;
    private RoomView roomView;
    private GameView gameView;
    private RummyGameModel gameModel;
    private RummyConfigStore configStore;
    private RummyConfigStore.AppConfig appConfig;

    @Override
    /** Initializes scenes, binds model callbacks, and starts discovery on app launch. */
    public void start(Stage stage) {
        primaryStage = stage;
        gameModel = new RummyGameModel();
        configStore = new RummyConfigStore();

        String fallbackUsername = gameModel.generateUsername();
        try {
            appConfig = configStore.loadOrCreateDefaults(fallbackUsername);
        } catch (IOException exception) {
            appConfig = RummyConfigStore.AppConfig.defaults(fallbackUsername);
            log("Failed to load config, using defaults: " + exception.getClass().getSimpleName() + " - " + exception.getMessage());
        }

        gameModel.setLastRuleset(appConfig.lastRuleset());

        homeView = new HomeView(
                gameModel.getDiscoveredServersObservable(),
                appConfig.username(),
                () -> {
            String username = homeView.ensuredUsername();
            gameModel.createNewRoom(username);
        });
        homeView.setOnUsernameCommitted(this::persistUsername);
        homeView.setOnJoinRoom(room -> {
            String username = homeView.ensuredUsername();
            gameModel.joinDiscoveredRoom(room, username);
        });

        roomView = new RoomView();
        roomView.setOnApplyPreset(variant -> {
            RoomSettings ruleset = RoomSettings.forVariant(variant, 1, (Integer) null);
            persistLastRuleset(ruleset);
            gameModel.applyPreset(variant);
        });
        roomView.setOnApplyRules(settings -> {
            persistLastRuleset(settings);
            gameModel.applyRules(settings);
        });
        roomView.setOnReady(() -> gameModel.requestStartGame());

        gameView = new GameView();
        gameView.setOnDrawPileClicked(unused -> gameModel.drawFromDeck());
        gameView.setOnDiscardPileClicked(unused -> gameModel.drawFromDiscard());
        gameView.setOnDiscardSelected(card -> gameModel.discardCard(card));
        gameView.setOnMeldSelected(groups -> gameModel.meldCards(groups));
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

    private void log(String message) {
        System.out.println("[RummyApp] " + message);
    }

    private void persistUsername(String username) {
        appConfig = new RummyConfigStore.AppConfig(username, appConfig.lastRuleset());
        try {
            configStore.save(appConfig);
        } catch (IOException exception) {
            log("Failed to save config: " + exception.getClass().getSimpleName() + " - " + exception.getMessage());
        }
    }

    private void persistLastRuleset(RoomSettings ruleset) {
        RoomSettings lastRuleset = ruleset == null
                ? RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null)
                : ruleset;
        gameModel.setLastRuleset(lastRuleset);
        appConfig = new RummyConfigStore.AppConfig(appConfig.username(), lastRuleset);
        try {
            configStore.save(appConfig);
        } catch (IOException exception) {
            log("Failed to save config: " + exception.getClass().getSimpleName() + " - " + exception.getMessage());
        }
    }

    @Override
    /** Stops model services and delegates shutdown to JavaFX Application. */
    public void stop() throws Exception {
        if (homeView != null) {
            persistUsername(homeView.ensuredUsername());
        }
        gameModel.stop();
        super.stop();
    }
}
