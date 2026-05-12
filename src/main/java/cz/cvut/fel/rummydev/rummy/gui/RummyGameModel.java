package cz.cvut.fel.rummydev.rummy.gui;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.Game;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import cz.cvut.fel.rummydev.rummy.core.State;
import cz.cvut.fel.rummydev.rummy.core.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.cvut.fel.rummydev.rummy.net.LanAddressResolver;
import cz.cvut.fel.rummydev.rummy.net.LanClient;
import cz.cvut.fel.rummydev.rummy.net.LanDiscoveredRoom;
import cz.cvut.fel.rummydev.rummy.net.LanDiscoveryService;
import cz.cvut.fel.rummydev.rummy.net.LanServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.io.IOException;
import java.net.BindException;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Centralized GUI model that manages all application state and coordinates
 * between the network layer (LanClient/LanServer) and the presentation layer (Views).
 * Uses composition with core and net classes, providing a single source of truth for GUI state.
 */
public class RummyGameModel {
    private static final Logger LOGGER = LoggerFactory.getLogger(RummyGameModel.class);
    private static final int BASE_PORT = 23174;
    private static final int MAX_PORT = 65535;

    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "rummy-network");
        thread.setDaemon(true);
        return thread;
    });

    private final LanDiscoveryService discoveryService = new LanDiscoveryService();
    private volatile LanServer localServer;
    private volatile LanClient localClient;
    private volatile RoomSettings lastRuleset = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null);

    // Observable properties exposed to views
    public final ObservableList<LanDiscoveredRoom> discoveredServers = FXCollections.observableArrayList();
    public final ObservableList<String> chatMessages = FXCollections.observableArrayList();
    public final StringProperty currentRoomEndpoint = new SimpleStringProperty("");
    public final ObjectProperty<Event.AnnounceRoom> lastAnnouncedRoom = new SimpleObjectProperty<>();
    public final ObjectProperty<State> currentState = new SimpleObjectProperty<>();

    // Event listeners
    private Consumer<String> onLog;
    private Consumer<String> onErrorLog;
    private Consumer<Event> onEventLog;

    /** Creates the GUI model and initializes observable state containers. */
    public RummyGameModel() {
    }

    /** Sets last-used ruleset applied automatically when hosting a new room. */
    public void setLastRuleset(RoomSettings ruleset) {
        this.lastRuleset = ruleset == null
                ? RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, (Integer) null)
                : ruleset;
    }

    /** Starts LAN room discovery and updates observable server list. */
    public void startDiscovery() {
        try {
            discoveryService.startListening(rooms -> Platform.runLater(() -> discoveredServers.setAll(rooms)));
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed to start LAN discovery", exception));
        }
    }

    /** Generates a random fallback username for the local player. */
    public String generateUsername() {
        String[] adjectives = {
                "Swift", "Brave", "Clever", "Witty", "Nimble", "Bold", "Calm", "Lucky",
                "Merry", "Shiny", "Quiet", "Gentle", "Bright", "Cool", "Rapid", "Tidy"
        };
        String[] nouns = {
                "Fox", "Otter", "Eagle", "Panda", "Wolf", "Hawk", "Lynx", "Raven",
                "Turtle", "Falcon", "Badger", "Tiger", "Swan", "Viper", "Orca", "Koala"
        };
        String adjective = adjectives[ThreadLocalRandom.current().nextInt(adjectives.length)];
        String noun = nouns[ThreadLocalRandom.current().nextInt(nouns.length)];
        int randomNumber = ThreadLocalRandom.current().nextInt(1, 100);
        return adjective + noun + randomNumber;
    }

    /** Sets an application log callback for persisted log output. */
    public void setOnLog(Consumer<String> onLog) {
        this.onLog = onLog;
    }

    /** Sets an application error-log callback for persisted log output. */
    public void setOnErrorLog(Consumer<String> onErrorLog) {
        this.onErrorLog = onErrorLog;
    }

    /** Sets a callback for logging game events. */
    public void setOnEventLog(Consumer<Event> onEventLog) {
        this.onEventLog = onEventLog;
    }

    /** Stops networking/discovery and releases resources held by model. */
    public void stop() {
        try {
            if (localClient != null) {
                localClient.disconnect();
                localClient = null;
            }
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Error while disconnecting client", exception));
        }

        try {
            if (localServer != null) {
                localServer.stop();
                localServer = null;
            }
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Error while stopping local server", exception));
        }

        try {
            discoveryService.stop();
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Error while stopping discovery service", exception));
        }

        networkExecutor.shutdownNow();
    }

    /** Hosts a new local room server and joins it as the given username. */
    public void createNewRoom(String username) {
        if (localServer != null && localServer.isRunning()) {
            log("Server is already running on port " + localServer.port());
            return;
        }

        log("Starting local room server...");

        networkExecutor.submit(() -> {
            LanServer server = null;
            LanClient client = null;
            try {
                Platform.runLater(chatMessages::clear);
                final LanServer finalServer = server = startServerOnAvailablePort(BASE_PORT);
                discoveryService.startBroadcasting(
                        finalServer::port,
                        () -> new Event.AnnounceRoom(
                                finalServer.game().getRoomPlayers().toArray(new User[0]),
                                finalServer.game().getMaxPlayers(),
                                null,
                        finalServer.game().getRoomSettings(),
                        finalServer.game().getReadyPlayers()
                        )
                );
                final LanClient finalClient = client = connectAndJoinLocalRoom(finalServer.port(), username);
                
                // Apply last-used ruleset immediately.
                finalClient.send(new Event.EditSettings(lastRuleset));
                
                localServer = server;
                localClient = client;
                final int boundPort = finalServer.port();
                Platform.runLater(() -> {
                    currentRoomEndpoint.set("hosting on port " + boundPort);
                    log("Local room server started on port " + boundPort);
                    updateRoomUi();
                });
            } catch (RuntimeException | IOException exception) {
                if (client != null) {
                    client.disconnect();
                }
                if (server != null) {
                    server.stop();
                }
                final String errorSummary = summarizeException("Failed to start local room server", exception);
                Platform.runLater(() -> errorLog(errorSummary));
            }
        });
    }

    /** Connects to a discovered room and joins it as the given username. */
    public void joinDiscoveredRoom(LanDiscoveredRoom discoveredServer, String username) {
        if (localClient != null && localClient.isConnected()) {
            log("Already connected to a room. Restart the app to join another room.");
            return;
        }
        if (localServer != null && localServer.isRunning()) {
            log("Already hosting a room. Restart the app to join another room.");
            return;
        }

        log("Joining room at " + discoveredServer.hostIp() + ":" + discoveredServer.port() + "...");

        networkExecutor.submit(() -> {
            LanClient client = null;
            try {
                Platform.runLater(chatMessages::clear);
                client = createLocalClient(username);
                client.setOnEventReceived(this::handleEventReceived);
                client.connect(discoveredServer.hostIp(), discoveredServer.port());
                client.send(new Event.JoinRoom(new User(username, client.localIpAddress())));
                localClient = client;

                Platform.runLater(() -> {
                    currentRoomEndpoint.set("joined " + discoveredServer.hostIp() + ":" + discoveredServer.port());
                    updateRoomUi();
                });
            } catch (RuntimeException | IOException exception) {
                if (client != null) {
                    client.disconnect();
                }
                final String errorSummary = summarizeException("Failed to join room", exception);
                Platform.runLater(() -> errorLog(errorSummary));
            }
        });
    }

    /** Applies a predefined ruleset variant if current user is host. */
    public void applyPreset(RoomSettings.RummyVariant variant) {
        LanClient client = localClient;
        Event.AnnounceRoom room = lastAnnouncedRoom.get();
        if (client == null || !client.isConnected() || room == null) {
            log("Cannot apply preset right now.");
            return;
        }
        if (!isCurrentUserHost()) {
            log("Only host can change rules.");
            return;
        }

        try {
            RoomSettings settings = RoomSettings.forVariant(variant, 1, null);
            client.send(new Event.EditSettings(settings));
            log("Requested preset change to " + RoomSettings.variationDisplayName(variant));
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed to apply preset", exception));
        }
    }

    /** Applies custom room rules if current user is host. */
    public void applyRules(RoomSettings settings) {
        LanClient client = localClient;
        Event.AnnounceRoom room = lastAnnouncedRoom.get();
        if (client == null || !client.isConnected() || room == null) {
            log("Cannot apply rules right now.");
            return;
        }
        if (!isCurrentUserHost()) {
            log("Only host can change rules.");
            return;
        }

        try {
            client.send(new Event.EditSettings(settings));
            log("Requested custom rule update");
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed to apply room rules", exception));
        }
    }

    /** Announces readiness to start game for current user. */
    public void requestStartGame() {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            log("Cannot start game right now.");
            return;
        }
        runClientAction("announce readiness", () -> client.send(new Event.AnnounceReady(client.username(), true)));
    }

    /** Requests that the room owner add a bot. */
    public void addBot() {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            log("Cannot add bot right now.");
            return;
        }
        if (!isCurrentUserHost()) {
            log("Only host can add bots.");
            return;
        }
        runClientAction("add bot", () -> client.send(new Event.AddBot()));
    }

    /** Requests removing the given player or leaves the room when targeting the local user. */
    public void removePlayer(String username) {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            log("Cannot remove player right now.");
            return;
        }

        String targetUsername = username == null || username.isBlank() ? client.username() : username;
        if (targetUsername.equals(client.username())) {
            leaveRoom();
            return;
        }

        runClientAction("remove player", () -> client.send(new Event.RemovePlayer(targetUsername)));
    }

    /** Leaves the current room and tears down any local hosting server. */
    public void leaveRoom() {
        LanClient client = localClient;
        if (client == null) {
            return;
        }

        try {
            if (client.isConnected()) {
                client.send(new Event.RemovePlayer(client.username()));
            }
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed to leave room", exception));
        } finally {
            try {
                client.disconnect();
            } catch (RuntimeException exception) {
                errorLog(summarizeException("Failed while disconnecting from room", exception));
            }
            localClient = null;

            if (localServer != null && localServer.isRunning()) {
                try {
                    localServer.stop();
                } catch (RuntimeException exception) {
                    errorLog(summarizeException("Failed while stopping hosted room", exception));
                }
                localServer = null;
            }

            Platform.runLater(() -> {
                currentRoomEndpoint.set("");
                lastAnnouncedRoom.set(null);
                currentState.set(null);
                chatMessages.clear();
            });
        }
    }

    /** Sends draw-from-deck action for current local player. */
    public void drawFromDeck() {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        Integer selfPlayerId = client.state().selfPlayerId();
        if (selfPlayerId == null) {
            return;
        }
        runClientAction("draw from deck", () -> client.send(new Event.Draw(selfPlayerId, null)));
    }

    /** Sends draw-from-discard action for current local player. */
    public void drawFromDiscard() {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        Integer selfPlayerId = client.state().selfPlayerId();
        if (selfPlayerId == null) {
            return;
        }
        runClientAction("draw from discard", () -> client.send(new Event.DrawFromDiscard(selfPlayerId)));
    }

    /** Sends discard action for current local player. */
    public void discardCard(Card card) {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        Integer selfPlayerId = client.state().selfPlayerId();
        if (selfPlayerId == null) {
            return;
        }
        runClientAction("discard card", () -> client.send(new Event.Discard(selfPlayerId, card)));
    }

    /** Sends one meld action containing all selected meld groups when selection is valid. */
    public void meldCards(List<List<Card>> selectedGroups) {
        LanClient client = localClient;
        if (client == null || !client.isConnected() || selectedGroups == null || selectedGroups.isEmpty()) {
            return;
        }
        Integer selfPlayerId = client.state().selfPlayerId();
        if (selfPlayerId == null) {
            return;
        }

        Card[][] meldGroups = new Card[selectedGroups.size()][];
        for (int i = 0; i < selectedGroups.size(); i++) {
            List<Card> group = selectedGroups.get(i);
            if (group == null || group.size() < 3) {
                return;
            }
            meldGroups[i] = group.toArray(new Card[0]);
        }

        runClientAction("create meld", () -> client.send(new Event.Meld(selfPlayerId, meldGroups)));
    }

    /** Sends add-to-meld action for current local player. */
    public void addToMeld(int meldId, Card selectedCard) {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        State state = client.state();
        Integer selfPlayerId = state.selfPlayerId();
        if (selfPlayerId == null) {
            return;
        }

        String reason = state.canAddToMeldReason(selfPlayerId, meldId, selectedCard);
        if (reason != null) {
            log("Cannot add card to meld: " + reason);
            return;
        }
        runClientAction("add card to meld", () -> client.send(new Event.AddToMeld(selfPlayerId, meldId, selectedCard)));
    }

    /** Sends a trimmed chat message when non-empty and connected. */
    public void sendChat(String message) {
        LanClient client = localClient;
        if (client == null || !client.isConnected()) {
            return;
        }
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        runClientAction("send chat message", () -> client.send(new Event.ChatMessage(client.username(), trimmed, false)));
    }

    /** Returns username of the connected local client, or null when absent. */
    public String getCurrentUsername() {
        LanClient client = localClient;
        return client == null ? null : client.username();
    }

    /** Returns current mutable state object, or null when no client exists. */
    private State getState() {
        LanClient client = localClient;
        return client == null ? null : client.state();
    }

    /** Returns true when current local user is host of the active room. */
    public boolean isCurrentUserHost() {
        Event.AnnounceRoom room = lastAnnouncedRoom.get();
        if (room == null || room.players() == null || room.players().length == 0) {
            return false;
        }
        String currentUsername = getCurrentUsername();
        String firstPlayerUsername = room.players()[0].username();
        return currentUsername != null && currentUsername.equals(firstPlayerUsername);
    }

    private void handleEventReceived(Event event) {
        try {
            // Log raw event
            logEvent("RECEIVED", event);

            if (event instanceof Event.AnnounceRoom announceRoom) {
                Platform.runLater(() -> {
                    lastAnnouncedRoom.set(announceRoom);
                    updateRoomUi();
                });
                return;
            }

            if (event instanceof Event.AnnounceReady) {
                Platform.runLater(() -> {
                    LanClient client = localClient;
                    if (client != null) {
                        refreshStateProperty(client.state());
                    }
                });
                return;
            }

            if (event instanceof Event.Start || event instanceof Event.StartRound || event instanceof Event.Draw
                    || event instanceof Event.DrawFromDiscard || event instanceof Event.Discard || event instanceof Event.Meld
                    || event instanceof Event.AddToMeld || event instanceof Event.EndRound || event instanceof Event.End) {
                Platform.runLater(() -> {
                    LanClient client = localClient;
                    if (client != null) {
                        State newState = client.state();
                        log("Setting state from " + event.getClass().getSimpleName() + " - roundStarted=" + newState.roundStarted());
                        refreshStateProperty(newState);
                    }
                });
            }

            if (event instanceof Event.ChatMessage chatMessage) {
                Platform.runLater(() -> {
                    String prefix = chatMessage.system() ? "[SYSTEM] " : "[" + chatMessage.senderUsername() + "] ";
                    chatMessages.add(prefix + chatMessage.message());
                });
                return;
            }

            if (event instanceof Event.InvalidEventRejected rejected) {
                log("Server rejected event: " + rejected.reason());
            }
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed while handling incoming event", exception));
        }
    }

    private void runClientAction(String actionName, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            errorLog(summarizeException("Failed to " + actionName, exception));
        }
    }

    private void updateRoomUi() {
        Event.AnnounceRoom room = lastAnnouncedRoom.get();
        if (room == null) {
            return;
        }
    }

    /** Returns true when the given username is marked ready in the latest room announcement. */
    public boolean isPlayerReady(String username) {
        Event.AnnounceRoom room = lastAnnouncedRoom.get();
        return room != null && room.readyPlayers() != null && room.readyPlayers().contains(username);
    }

    private void refreshStateProperty(State state) {
        // State is mutable and reused by LanClient; force property change notifications for listeners.
        currentState.set(null);
        currentState.set(state);
    }

    private void log(String message) {
        LOGGER.info("{}", message);
        if (onLog != null) {
            onLog.accept(message);
        }
    }

    private void errorLog(String message) {
        LOGGER.error("{}", message);
        if (onErrorLog != null) {
            onErrorLog.accept(message);
        }
    }

    private void logEvent(String direction, Event event) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            String json = mapper.writeValueAsString(event);
            log(direction + ": " + json);
            if (onEventLog != null) {
                onEventLog.accept(event);
            }
        } catch (Exception e) {
            String eventType = event.getClass().getSimpleName();
            log(eventType + " " + direction + " (JSON serialization failed)");
        }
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
        LanClient client = createLocalClient(username);
        client.setOnEventReceived(this::handleEventReceived);
        client.connect(LanAddressResolver.preferredLocalHostAddress(), serverPort);
        client.send(new Event.JoinRoom(new User(username, client.localIpAddress())));
        return client;
    }

    private LanClient createLocalClient(String username) {
        return new LanClient(username, new State(username));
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
}
