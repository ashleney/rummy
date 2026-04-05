package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.Game;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import cz.cvut.fel.rummydev.rummy.core.State;
import cz.cvut.fel.rummydev.rummy.core.User;
import cz.cvut.fel.rummydev.rummy.net.LanClient;
import cz.cvut.fel.rummydev.rummy.net.LanAddressResolver;
import cz.cvut.fel.rummydev.rummy.net.LanDiscoveredRoom;
import cz.cvut.fel.rummydev.rummy.net.LanDiscoveryService;
import cz.cvut.fel.rummydev.rummy.net.LanServer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.BindException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;


public class RummyApp extends Application {
    private static final int BASE_PORT = 23174;
    private static final int MAX_PORT = 65535;

    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rummy-network");
        thread.setDaemon(true);
        return thread;
    });

    private volatile LanServer localServer;
    private volatile LanClient localClient;
    private final LanDiscoveryService discoveryService = new LanDiscoveryService();
    private volatile Event.AnnounceRoom lastAnnouncedRoom;
    private volatile String currentRoomEndpoint;

    private final ObservableList<String> roomPlayers = FXCollections.observableArrayList();
    private final ObservableList<LanDiscoveredRoom> discoveredServers = FXCollections.observableArrayList();

    private Stage primaryStage;
    private Scene homeScene;
    private Scene roomScene;
    private HomeView homeView;
    private RoomView roomView;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        primaryStage = stage;

        homeView = new HomeView(discoveredServers, generateRandomUsername(), this::createNewRoom);
        homeView.setOnJoinRoom(this::joinDiscoveredRoom);

        roomView = new RoomView(roomPlayers);
        roomView.setOnApplyPreset(this::applyPreset);
        roomView.setOnApplyRules(this::applyRules);

        homeScene = new Scene(homeView, 520, 380);
        roomScene = new Scene(roomView);

        stage.setTitle("Rummy Game");
        stage.setScene(homeScene);
        stage.show();

        discoveryService.startListening(rooms -> Platform.runLater(() -> discoveredServers.setAll(rooms)));
        log("Started application");
    }

    private void createNewRoom() {
        LanServer runningServer = localServer;
        if (runningServer != null && runningServer.isRunning()) {
            log("Server is already running on port " + runningServer.port());
            return;
        }

        homeView.setCreateRoomEnabled(false);
        log("Starting local room server...");
        final String selectedUsername = currentUsername();

        networkExecutor.submit(() -> {
            LanServer server = null;
            LanClient client = null;
            try {
                server = startServerOnAvailablePort(BASE_PORT);
                discoveryService.startBroadcasting(server::port, server.game()::getRoomState);
                client = connectAndJoinLocalRoom(server.port(), selectedUsername);
                localServer = server;
                localClient = client;
                final int boundPort = server.port();
                Platform.runLater(() -> {
                    currentRoomEndpoint = "hosting on port " + boundPort;
                    log("Local room server started on port " + boundPort);
                    refreshRoomUi();
                    primaryStage.setScene(roomScene);
                    primaryStage.sizeToScene();
                    homeView.setCreateRoomEnabled(true);
                });
            } catch (RuntimeException | IOException exception) {
                if (client != null) {
                    client.disconnect();
                }
                if (server != null) {
                    server.stop();
                }

                final String errorSummary = summarizeException("Failed to start local room server", exception);
                Platform.runLater(() -> {
                    log(errorSummary);
                    homeView.setCreateRoomEnabled(true);
                });
            }
        });
    }

    private void joinDiscoveredRoom(LanDiscoveredRoom discoveredServer) {
        if (localClient != null && localClient.isConnected()) {
            log("Already connected to a room. Restart the app to join another room.");
            return;
        }
        if (localServer != null && localServer.isRunning()) {
            log("Already hosting a room. Restart the app to join another room.");
            return;
        }

        homeView.setCreateRoomEnabled(false);
        log("Joining room at " + discoveredServer.hostIp() + ":" + discoveredServer.port() + "...");
        final String selectedUsername = currentUsername();

        networkExecutor.submit(() -> {
            LanClient client = null;
            try {
                client = new LanClient(selectedUsername, new State(selectedUsername));
                client.setOnEventReceived(this::onClientEventReceived);
                client.connect(discoveredServer.hostIp(), discoveredServer.port());
                client.joinRoom(new User(selectedUsername, client.localIpAddress()));
                localClient = client;

                Platform.runLater(() -> {
                    currentRoomEndpoint = "joined " + discoveredServer.hostIp() + ":" + discoveredServer.port();
                    refreshRoomUi();
                    primaryStage.setScene(roomScene);
                    primaryStage.sizeToScene();
                    homeView.setCreateRoomEnabled(true);
                });
            } catch (RuntimeException | IOException exception) {
                if (client != null) {
                    client.disconnect();
                }
                final String errorSummary = summarizeException("Failed to join room", exception);
                Platform.runLater(() -> {
                    log(errorSummary);
                    homeView.setCreateRoomEnabled(true);
                });
            }
        });
    }

    private void applyPreset(RoomSettings.RummyVariant variant) {
        LanClient client = localClient;
        Event.AnnounceRoom room = lastAnnouncedRoom;
        if (client == null || !client.isConnected() || room == null) {
            log("Cannot apply preset right now.");
            return;
        }
        if (!isCurrentUserHost(room)) {
            log("Only host can change rules.");
            return;
        }

        RoomSettings settings = RoomSettings.forVariant(variant, 1, 0);
        client.editSettings(settings);
        log("Requested preset change to " + RoomSettings.variationDisplayName(variant));
    }

    private void applyRules(RoomSettings settings) {
        LanClient client = localClient;
        Event.AnnounceRoom room = lastAnnouncedRoom;
        if (client == null || !client.isConnected() || room == null) {
            log("Cannot apply rules right now.");
            return;
        }
        if (!isCurrentUserHost(room)) {
            log("Only host can change rules.");
            return;
        }

        client.editSettings(settings);
        log("Requested custom rule update");
    }

    private LanServer startServerOnAvailablePort(int startPort) throws IOException {
        for (int port = startPort; port <= MAX_PORT; port++) {
            LanServer candidate = new LanServer(new Game(4));
            try {
                candidate.start(port);
                return candidate;
            } catch (BindException ignored) {
                // Try next port.
            } catch (IOException ioException) {
                if (candidate.isRunning()) {
                    candidate.stop();
                }
                throw ioException;
            }
        }
        throw new IOException("No available port found from " + startPort + " to " + MAX_PORT);
    }

    private LanClient connectAndJoinLocalRoom(int serverPort, String username) throws IOException {
        LanClient client = new LanClient(username, new State(username));
        client.setOnEventReceived(this::onClientEventReceived);
        client.connect(LanAddressResolver.preferredLocalHostAddress(), serverPort);
        client.joinRoom(new User(username, client.localIpAddress()));
        return client;
    }

    private void onClientEventReceived(Event event) {
        if (event instanceof Event.AnnounceRoom announceRoom) {
            lastAnnouncedRoom = announceRoom;
            Platform.runLater(this::refreshRoomUi);
        }
    }

    private void refreshRoomUi() {
        Event.AnnounceRoom room = lastAnnouncedRoom;
        if (room == null) {
            roomPlayers.setAll();
            roomView.setHeader("Room UI");
            roomView.setCurrentPresetText("Current preset: Custom");
            roomView.setRuleControlsEditable(false);
            primaryStage.sizeToScene();
            return;
        }

        List<String> rows = new ArrayList<>();
        for (int i = 0; i < room.players().length; i++) {
            User user = room.players()[i];
            String suffix = i == 0 ? " [HOST]" : "";
            rows.add(user.username() + " @ " + user.ipAddress() + suffix);
        }
        roomPlayers.setAll(rows);

        RoomSettings settings = room.settings();
        Optional<RoomSettings.RummyVariant> preset = settings == null ? Optional.empty() : settings.matchingPresetVariation();
        String presetText = preset.map(RoomSettings::variationDisplayName).orElse("Custom");
        roomView.setCurrentPresetText("Current preset: " + presetText);
        roomView.populateFromSettings(settings);
        roomView.setRuleControlsEditable(isCurrentUserHost(room));

        String endpoint = currentRoomEndpoint;
        if (endpoint == null || endpoint.isBlank()) {
            roomView.setHeader("Room UI");
        } else {
            roomView.setHeader("Room UI (" + endpoint + ")");
        }

        Platform.runLater(primaryStage::sizeToScene);
    }

    private boolean isCurrentUserHost(Event.AnnounceRoom room) {
        LanClient client = localClient;
        if (client == null || !client.isConnected() || room.players().length == 0) {
            return false;
        }
        return room.players()[0].username().equals(client.username());
    }

    private String currentUsername() {
        String typed = homeView.username();
        if (typed == null) {
            return generateRandomUsername();
        }
        String trimmed = typed.trim();
        if (trimmed.isEmpty()) {
            String generated = generateRandomUsername();
            Platform.runLater(() -> homeView.setUsername(generated));
            return generated;
        }
        return trimmed;
    }

    private static String generateRandomUsername() {
        int randomNumber = ThreadLocalRandom.current().nextInt(100000, 1000000);
        return Integer.toString(randomNumber);
    }

    private void log(String message) {
        System.out.println("[RummyApp] " + message);
    }

    private String summarizeException(String prefix, Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null) {
            root = root.getCause();
        }

        String message = throwable.getMessage() == null ? "(no message)" : throwable.getMessage();
        String rootMessage = root.getMessage() == null ? "(no message)" : root.getMessage();

        return prefix
                + ": "
                + throwable.getClass().getSimpleName()
                + " - "
                + message
                + " | root: "
                + root.getClass().getSimpleName()
                + " - "
                + rootMessage;
    }

    @Override
    public void stop() throws Exception {
        LanClient runningClient = localClient;
        if (runningClient != null) {
            runningClient.disconnect();
            localClient = null;
        }

        LanServer runningServer = localServer;
        if (runningServer != null) {
            runningServer.stop();
            localServer = null;
        }

        discoveryService.stop();

        networkExecutor.shutdownNow();
        super.stop();
    }
}
