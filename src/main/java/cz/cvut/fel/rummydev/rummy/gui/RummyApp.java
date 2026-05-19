package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.io.File;


public class RummyApp extends Application {
    private static final DateTimeFormatter LOG_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Stage primaryStage;
    private Scene roomScene;
    private Scene gameScene;
    private HomeView homeView;
    private RoomView roomView;
    private GameView gameView;
    private RummyGameModel gameModel;
    private RummyConfigStore configStore;
    private RummyConfigStore.AppConfig appConfig;
    private FileChannel instanceLockChannel;
    private FileLock instanceLock;
    private boolean primaryInstance;
    private final Path logDirectory = Paths.get(System.getProperty("user.home"), "rummy");
    private final Path logFilePath = logDirectory.resolve("rummy-" + LocalDate.now().format(DateTimeFormatter.ISO_DATE) + ".log");
    private final Path eventLogFilePath = logDirectory.resolve("rummy-" + LocalDate.now().format(DateTimeFormatter.ISO_DATE) + ".jsonl");
    private final Path instanceLockPath = Paths.get(System.getProperty("user.home"), ".rummy", "app.lock");

    @Override
    /** Initializes scenes, binds model callbacks, and starts discovery on app launch. */
    public void start(Stage stage) {
        primaryStage = stage;
        configStore = new RummyConfigStore();
        String fallbackUsername = generateFallbackUsername();
        primaryInstance = acquireInstanceLock();
        appConfig = loadAppConfig(fallbackUsername);

        System.setProperty("rummy.log.level", appConfig.logLevel());
        System.setProperty("rummy.log.file", logFilePath.toString());

        gameModel = new RummyGameModel();
        gameModel.setOnLog(message -> logger().info("{}", message));
        gameModel.setOnErrorLog(message -> logger().error("{}", message));
        gameModel.setOnEventLog(this::appendEventLog);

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
            RoomSettings ruleset = RoomSettings.forVariant(variant, 1, null);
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
        gameView.onMeldNow = selectedCards -> gameModel.meldCards(List.of(selectedCards));
        gameView.onDiscardSelected = card -> gameModel.discardCard(card);
        gameView.onMeldSelected = groups -> gameModel.meldCards(groups);
        gameView.onAddToMeld = (meldId, card) -> gameModel.addToMeld(meldId, card);
        gameView.onChatSend = message -> gameModel.sendChat(message);
        gameView.bindChatMessages(gameModel.chatMessages);

        Scene homeScene = new Scene(homeView, 520, 380);
        roomScene = new Scene(roomView);
        gameScene = new Scene(gameView);

        stage.setTitle("Rummy Game");
        stage.setScene(homeScene);
        stage.show();

        gameModel.startDiscovery();
        logger().info("Started application");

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
        logger().info("{}", message);
    }

    private void appendEventLog(Event event) {
        try {
            Files.createDirectories(logDirectory);
            String jsonLine = Event.write(event) + System.lineSeparator();
            Files.writeString(eventLogFilePath, jsonLine, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            logger().error("Failed to append event log", exception);
        }
    }

    private void openLogFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select a Game Log File to Replay");
        try {
            Files.createDirectories(logDirectory);
        } catch (IOException exception) {
            log("Failed to prepare log directory: " + exception.getMessage());
            return;
        }
        fileChooser.setInitialDirectory(logDirectory.toFile());
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("JSON Event Logs (*.jsonl)", "*.jsonl"),
                new FileChooser.ExtensionFilter("All Files (*.*)", "*.*")
        );

        File selectedFile = fileChooser.showOpenDialog(primaryStage);
        if (selectedFile == null) {
            logger().info("No log file selected");
            return;
        }

        try {
            List<Event> events = loadEventsFromLogFile(selectedFile.toPath());
            if (events.isEmpty()) {
                log("No valid events found in log file");
                return;
            }

            ReplayView replayView = new ReplayView(events);
            Scene replayScene = new Scene(replayView);
            Stage replayStage = new Stage();
            replayStage.setTitle("Game Replay - " + selectedFile.getName());
            replayStage.setScene(replayScene);
            replayStage.setWidth(1200);
            replayStage.setHeight(800);
            replayStage.show();
            logger().info("Loaded {} events from {}", events.size(), selectedFile.getName());
        } catch (IOException exception) {
            logger().error("Failed to load log file", exception);
        }
    }

    private List<Event> loadEventsFromLogFile(Path filePath) throws IOException {
        List<Event> events = new ArrayList<>();
        List<String> lines = Files.readAllLines(filePath, StandardCharsets.UTF_8);

        for (String line : lines) {
            line = line.trim();
            if (!line.startsWith("{")) {
                continue; // Skip empty lines and timestamped log messages
            }
            try {
                Event event = Event.read(line);
                events.add(event);
            } catch (Exception e) {
                logger().warn("Skipped invalid event line", e);
            }
        }

        int firstRoundStart = -1;
        for (int i = 0; i < events.size(); i++) {
            if (events.get(i) instanceof Event.StartRound) {
                firstRoundStart = i;
                break;
            }
        }
        if (firstRoundStart > 0) {
            events = new ArrayList<>(events.subList(firstRoundStart, events.size()));
        }

        return events;
    }

    private void persistUsername(String username) {
        appConfig = new RummyConfigStore.AppConfig(username, appConfig.lastRuleset(), appConfig.logLevel());
        if (!primaryInstance) {
            return;
        }
        try {
            configStore.save(appConfig);
        } catch (IOException exception) {
            logger().error("Failed to save config", exception);
        }
    }

    private void persistLastRuleset(RoomSettings ruleset) {
        RoomSettings lastRuleset = ruleset == null
                ? RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, null)
                : ruleset;
        gameModel.setLastRuleset(lastRuleset);
        appConfig = new RummyConfigStore.AppConfig(appConfig.username(), lastRuleset, appConfig.logLevel());
        try {
            configStore.save(appConfig);
        } catch (IOException exception) {
            logger().error("Failed to save config", exception);
        }
    }

    private org.slf4j.Logger logger() {
        return LoggerFactory.getLogger(RummyApp.class);
    }

    private boolean acquireInstanceLock() {
        try {
            Files.createDirectories(instanceLockPath.getParent());
            instanceLockChannel = FileChannel.open(instanceLockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            instanceLock = instanceLockChannel.tryLock();
            if (instanceLock == null) {
                closeInstanceLock();
                return false;
            }
            return true;
        } catch (Exception exception) {
            logger().warn("Failed to acquire application lock", exception);
            closeInstanceLock();
            return false;
        }
    }

    private RummyConfigStore.AppConfig loadAppConfig(String fallbackUsername) {
        try {
            if (Files.exists(configStore.configPath())) {
                RummyConfigStore.AppConfig loaded = configStore.loadOrCreateDefaults(fallbackUsername);
                if (!primaryInstance) {
                    return new RummyConfigStore.AppConfig(fallbackUsername, loaded.lastRuleset(), loaded.logLevel());
                }
                return loaded;
            }

            RummyConfigStore.AppConfig defaults = RummyConfigStore.AppConfig.defaults(fallbackUsername);
            if (primaryInstance) {
                configStore.save(defaults);
            }
            return defaults;
        } catch (IOException exception) {
            logger().warn("Failed to load config, using defaults", exception);
            return RummyConfigStore.AppConfig.defaults(fallbackUsername);
        }
    }

    private void closeInstanceLock() {
        try {
            if (instanceLock != null) {
                instanceLock.release();
            }
        } catch (IOException exception) {
            logger().warn("Failed to release application lock", exception);
        } finally {
            instanceLock = null;
            if (instanceLockChannel != null) {
                try {
                    instanceLockChannel.close();
                } catch (IOException exception) {
                    logger().warn("Failed to close application lock channel", exception);
                }
                instanceLockChannel = null;
            }
        }
    }

    private String generateFallbackUsername() {
        String[] adjectives = {
                "Swift", "Brave", "Clever", "Witty", "Nimble", "Bold", "Calm", "Lucky",
                "Merry", "Shiny", "Quiet", "Gentle", "Bright", "Cool", "Rapid", "Tidy"
        };
        String[] nouns = {
                "Fox", "Otter", "Eagle", "Panda", "Wolf", "Hawk", "Lynx", "Raven",
                "Turtle", "Falcon", "Badger", "Tiger", "Swan", "Viper", "Orca", "Koala"
        };
        java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
        String adjective = adjectives[random.nextInt(adjectives.length)];
        String noun = nouns[random.nextInt(nouns.length)];
        int randomNumber = random.nextInt(1, 100);
        return adjective + noun + randomNumber;
    }

    @Override
    /** Stops model services and delegates shutdown to JavaFX Application. */
    public void stop() throws Exception {
        if (homeView != null && primaryInstance) {
            persistUsername(homeView.ensuredUsername());
        }
        gameModel.stop();
        closeInstanceLock();
        super.stop();
    }
}
