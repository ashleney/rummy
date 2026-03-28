package cz.cvut.fel.rummydev.rummy.net;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.Game;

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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LanServer {
    private final Game game;
    private final Set<ClientConnection> connections;
    private final Map<Integer, ClientConnection> playerConnections;

    private volatile ExecutorService clientPool;

    private volatile boolean running;
    private volatile boolean announceOpenRoom;
    private volatile Thread acceptThread;
    private volatile ServerSocket serverSocket;
    private volatile int port;

    public LanServer(Game game) {
        this.game = game;
        this.connections = Collections.newSetFromMap(new ConcurrentHashMap<>());
        this.playerConnections = new ConcurrentHashMap<>();
        this.clientPool = null;
        this.running = false;
        this.announceOpenRoom = true;
        this.port = -1;
    }

    public Game game() {
        return game;
    }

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

    public boolean isRunning() {
        return running;
    }

    public int port() {
        return port;
    }

    public void setAnnounceOpenRoom(boolean announceOpenRoom) {
        this.announceOpenRoom = announceOpenRoom;
    }

    public void broadcastRoomAnnouncement() {
        if (!running) {
            return;
        }
        Event announce = game.getRoomState();
        for (ClientConnection connection : connections) {
            sendEvent(connection, announce);
        }
    }

    public Map<Integer, List<Event>> onClientEvent(int senderUserId, Event event) {
        Game.NetworkUpdate update = game.processNetworkEvent(senderUserId, event);
        Map<Integer, List<Event>> routed = update.eventsByUser();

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
                    sendEvent(connection, game.getRoomState());
                }
                ExecutorService pool = clientPool;
                if (pool != null) {
                    pool.submit(() -> handleClient(connection));
                } else {
                    closeConnection(connection);
                }
            } catch (IOException e) {
            }
        }
    }

    private void handleClient(ClientConnection connection) {
        try {
            String line;
            while (running && (line = connection.reader.readLine()) != null) {
                LanJsonProtocol.ClientMessage message = LanJsonProtocol.readClientMessage(line);
                connection.userId = message.senderUserId();
                playerConnections.put(message.senderUserId(), connection);
                onClientEvent(message.senderUserId(), message.event());
            }
        } catch (IOException ignored) {
        } finally {
            removeConnection(connection);
        }
    }

    private void dispatch(Map<Integer, List<Event>> eventsByUser) {
        for (Map.Entry<Integer, List<Event>> entry : eventsByUser.entrySet()) {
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
            String json = LanJsonProtocol.writeEvent(event);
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
        if (connection.userId != null) {
            playerConnections.remove(connection.userId);
            if (announceOpenRoom) {
                Game.NetworkUpdate update = game.processClientDisconnected(connection.userId);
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

    private static final class ClientConnection {
        private final Socket socket;
        private final BufferedReader reader;
        private final BufferedWriter writer;
        private volatile Integer userId;

        private ClientConnection(Socket socket) throws IOException {
            this.socket = socket;
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            this.userId = null;
        }
    }
}
