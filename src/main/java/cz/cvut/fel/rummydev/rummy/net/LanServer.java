package cz.cvut.fel.rummydev.rummy.net;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.Game;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LanServer {
    private static final Logger LOGGER = LoggerFactory.getLogger(LanServer.class);
    private final Game game;
    private final Set<ClientConnection> connections;
    private final Map<String, ClientConnection> playerConnections;

    private volatile ExecutorService clientPool;

    private volatile boolean running;
    private volatile boolean announceOpenRoom;
    private volatile Thread acceptThread;
    private volatile ServerSocket serverSocket;
    private volatile int port;

    /** Creates a LAN server bound to the provided game controller. */
    public LanServer(Game game) {
        this.game = game;
        this.connections = Collections.newSetFromMap(new ConcurrentHashMap<>());
        this.playerConnections = new ConcurrentHashMap<>();
        this.clientPool = null;
        this.running = false;
        this.announceOpenRoom = true;
        this.port = -1;
    }

    /** Returns server-side game controller used for routing and state transitions. */
    public Game game() {
        return game;
    }

    /** Starts accepting clients on given port; throws IOException when socket bind fails. */
    public synchronized void start(int port) throws IOException {
        if (running) {
            throw new IllegalStateException("Server already running");
        }
        this.serverSocket = new ServerSocket(port);
        this.port = port;
        this.running = true;
        this.clientPool = Executors.newCachedThreadPool();

        this.acceptThread = new Thread(this::acceptLoop, "lan-server-accept");
        this.acceptThread.setDaemon(true);
        this.acceptThread.start();
    }

    /** Stops accepting clients and closes all active connections. */
    public synchronized void stop() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        for (ClientConnection connection : connections) {
            closeConnection(connection);
        }
        connections.clear();
        playerConnections.clear();
        if (clientPool != null) {
            clientPool.shutdownNow();
            clientPool = null;
        }
        acceptThread = null;
        serverSocket = null;
        port = -1;
    }

    /** Returns true when the server accept loop is active. */
    public boolean isRunning() {
        return running;
    }

    /** Returns currently bound server port, or -1 when stopped. */
    public int port() {
        return port;
    }

    /** Enables or disables automatic open-room announcements after room changes. */
    public void setAnnounceOpenRoom(boolean announceOpenRoom) {
        this.announceOpenRoom = announceOpenRoom;
    }

    /** Broadcasts current room announcement to all connected sockets. */
    public void broadcastRoomAnnouncement() {
        if (!running) {
            return;
        }
        Event announce = new Event.AnnounceRoom(game.getRoomPlayers().toArray(new cz.cvut.fel.rummydev.rummy.core.User[0]), game.getMaxPlayers(), null, game.getRoomSettings(), game.getReadyPlayers());
        for (ClientConnection connection : connections) {
            sendEvent(connection, announce);
        }
    }

    /** Processes one client event, dispatches routed responses, and returns routed event map. */
    public Map<String, List<Event>> onClientEvent(String senderUsername, Event event) {
        Game.NetworkUpdate update = game.processNetworkEvent(senderUsername, event);
        Map<String, List<Event>> routed = update.eventsByUser();

        dispatch(routed);
        if (announceOpenRoom && update.shouldRebroadcastRoom()) {
            broadcastRoomAnnouncement();
        }
        return routed;
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                ClientConnection connection = new ClientConnection(socket);
                connections.add(connection);
                if (announceOpenRoom) {
                    sendEvent(connection, new Event.AnnounceRoom(game.getRoomPlayers().toArray(new cz.cvut.fel.rummydev.rummy.core.User[0]), game.getMaxPlayers(), null, game.getRoomSettings(), game.getReadyPlayers()));
                }
                ExecutorService pool = clientPool;
                if (pool != null) {
                    pool.submit(() -> handleClient(connection));
                } else {
                    closeConnection(connection);
                }
            } catch (IOException e) {
                if (running) {
                    logError("Accept loop failed", e);
                }
            } catch (RuntimeException e) {
                logError("Unexpected accept loop failure", e);
            }
        }
    }

    private void handleClient(ClientConnection connection) {
        try {
            String line;
            while (running && (line = connection.reader.readLine()) != null) {
                try {
                    Event.ClientMessage message = Event.readClientMessage(line);
                    connection.username = message.senderUsername();
                    playerConnections.put(message.senderUsername(), connection);

                    Event event = message.event();
                    if (event instanceof Event.JoinRoom joinRoom) {
                        String remoteIp = connection.socket.getInetAddress().getHostAddress();
                        event = new Event.JoinRoom(new cz.cvut.fel.rummydev.rummy.core.User(joinRoom.user().username(), remoteIp));
                    }

                    onClientEvent(message.senderUsername(), event);
                } catch (IOException parseException) {
                    logError("Failed to parse incoming client message", parseException);
                    break;
                } catch (RuntimeException exception) {
                    logError("Unexpected failure while handling client message", exception);
                    break;
                }
            }
        } catch (IOException e) {
            if (running) {
                logError("Client connection loop ended with I/O error", e);
            }
        } catch (RuntimeException e) {
            logError("Client connection loop crashed", e);
        } finally {
            removeConnection(connection);
        }
    }

    private void dispatch(Map<String, List<Event>> eventsByUser) {
        for (Map.Entry<String, List<Event>> entry : eventsByUser.entrySet()) {
            ClientConnection connection = playerConnections.get(entry.getKey());
            if (connection == null) {
                continue;
            }
            for (Event event : entry.getValue()) {
                sendEvent(connection, event);
            }
        }
    }

    private void sendEvent(ClientConnection connection, Event event) {
        try {
            String json = Event.write(event);
            String recipient = connection.username != null ? connection.username : "UNKNOWN";
            LOGGER.info("SENT to {}: {}", recipient, json);

            synchronized (connection.writer) {
                connection.writer.write(json);
                connection.writer.newLine();
                connection.writer.flush();
            }
        } catch (IOException e) {
            removeConnection(connection);
        }
    }

    private void removeConnection(ClientConnection connection) {
        connections.remove(connection);
        if (connection.username != null) {
            playerConnections.remove(connection.username);
            if (announceOpenRoom) {
                Game.NetworkUpdate update = game.processClientDisconnected(connection.username);
                dispatch(update.eventsByUser());
                if (update.shouldRebroadcastRoom()) {
                    broadcastRoomAnnouncement();
                }
            }
        }
        closeConnection(connection);
    }

    private static void closeConnection(ClientConnection connection) {
        try {
            connection.socket.close();
        } catch (IOException ignored) {
        }
    }

    private static void logError(String message, Exception exception) {
        LOGGER.error(message, exception);
    }

    private static final class ClientConnection {
        private final Socket socket;
        private final BufferedReader reader;
        private final BufferedWriter writer;
        private volatile String username;

        private ClientConnection(Socket socket) throws IOException {
            this.socket = socket;
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            this.username = null;
        }
    }
}
