package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;


public class RummyApp extends Application {
    private static final DateTimeFormatter LOG_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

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
    private final Path logFilePath = Paths.get(System.getProperty("user.home"), "rummy-semproj.log");

    @Override
    /** Initializes scenes, binds model callbacks, and starts discovery on app launch. */
    public void start(Stage stage) {
        primaryStage = stage;
        gameModel = new RummyGameModel();
        configStore = new RummyConfigStore();
        gameModel.setOnLog(message -> appendLogLine("[RummyGameModel] " + message));
        gameModel.setOnErrorLog(message -> appendLogLine("[RummyGameModel][ERROR] " + message));

        String fallbackUsername = gameModel.generateUsername();
        try {
            appConfig = configStore.loadOrCreateDefaults(fallbackUsername);
        } catch (IOException exception) {
            appConfig = RummyConfigStore.AppConfig.defaults(fallbackUsername);
            log("Failed to load config, using defaults: " + exception.getClass().getSimpleName() + " - " + exception.getMessage());
        }

        gameModel.setLastRuleset(appConfig.lastRuleset());

        homeView = new HomeView(
                gameModel.discoveredServers,
                appConfig.username(),
                () -> {
            String username = homeView.ensuredUsername();
            gameModel.createNewRoom(username);
        });
        homeView.onUsernameCommitted = this::persistUsername;
        homeView.onOpenLogFile = this::openLogFile;
        homeView.onJoinRoom = room -> {
            String username = homeView.ensuredUsername();
            gameModel.joinDiscoveredRoom(room, username);
        };

        roomView = new RoomView();
        roomView.onApplyPreset = variant -> {
            RoomSettings ruleset = RoomSettings.forVariant(variant, 1, (Integer) null);
            persistLastRuleset(ruleset);
            gameModel.applyPreset(variant);
        };
        roomView.onApplyRules = settings -> {
            persistLastRuleset(settings);
            gameModel.applyRules(settings);
        };
        roomView.onReady = () -> gameModel.requestStartGame();
        roomView.onLeaveRoom = gameModel::leaveRoom;
        roomView.onAddBot = gameModel::addBot;
        roomView.onKickPlayer = gameModel::removePlayer;

        gameView = new GameView();
        gameView.onDrawPileClicked = unused -> gameModel.drawFromDeck();
        gameView.onDiscardPileClicked = unused -> gameModel.drawFromDiscard();
        gameView.onDiscardSelected = card -> gameModel.discardCard(card);
        gameView.onMeldSelected = groups -> gameModel.meldCards(groups);
        gameView.onAddToMeld = (meldId, card) -> gameModel.addToMeld(meldId, card);
        gameView.onChatSend = message -> gameModel.sendChat(message);
        gameView.bindChatMessages(gameModel.chatMessages);

        homeScene = new Scene(homeView, 520, 380);
        roomScene = new Scene(roomView);
        gameScene = new Scene(gameView);

        stage.setTitle("Rummy Game");
        stage.setScene(homeScene);
        stage.show();

        gameModel.startDiscovery();
        log("Started application");

        // Listen to room updates and switch to room scene
        gameModel.lastAnnouncedRoom.addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                refreshRoomUi();
                if (primaryStage.getScene() != gameScene) {
                    primaryStage.setScene(roomScene);
                }
            }
        });

        // Listen to game state changes and switch scenes
        gameModel.currentState.addListener((obs, oldVal, newVal) -> {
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
        String endpoint = gameModel.currentRoomEndpoint.get();
        if (gameModel.lastAnnouncedRoom.get() != null) {
            roomView.renderRoom(gameModel.lastAnnouncedRoom.get(), endpoint, username, gameModel);
        }
        Platform.runLater(primaryStage::sizeToScene);
    }

    private void refreshGameUi(cz.cvut.fel.rummydev.rummy.core.State state) {
        if (state == null) {
            return;
        }
        String username = gameModel.getCurrentUsername();
        gameView.headerLabel.setText("Game (" + username + ")");
        gameView.refreshFromState(state, username);
        Platform.runLater(primaryStage::sizeToScene);
    }

    private void log(String message) {
        System.out.println("[RummyApp] " + message);
        appendLogLine("[RummyApp] " + message);
    }

    private void appendLogLine(String message) {
        String line = LocalDateTime.now().format(LOG_TIMESTAMP) + " " + message + System.lineSeparator();
        try {
            Files.writeString(logFilePath, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            System.err.println("[RummyApp] Failed to append log file: " + exception.getMessage());
        }
    }

    private void openLogFile() {
        try {
            Files.createDirectories(logFilePath.getParent());
            if (!Files.exists(logFilePath)) {
                Files.writeString(logFilePath, "", StandardCharsets.UTF_8, StandardOpenOption.CREATE);
            }
            if (!Desktop.isDesktopSupported()) {
                log("Desktop file opening is not supported on this platform.");
                return;
            }
            Desktop.getDesktop().open(logFilePath.toFile());
        } catch (IOException exception) {
            log("Failed to open log file: " + exception.getMessage());
        }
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
