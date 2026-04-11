package cz.cvut.fel.rummydev.rummy.net;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import cz.cvut.fel.rummydev.rummy.core.State;
import cz.cvut.fel.rummydev.rummy.core.User;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public class LanClient {
    private final String username;
    private final State state;
    private volatile boolean connected;
    private volatile @Nullable Socket socket;
    private volatile @Nullable BufferedReader reader;
    private volatile @Nullable BufferedWriter writer;
    private volatile @Nullable Thread receiveThread;
    private volatile @Nullable Consumer<Event> onEventReceived;

    /** Creates a LAN client bound to a username and mutable local state. */
    public LanClient(String username, State state) {
        this.username = username;
        this.state = state;
        this.connected = false;
    }

    /** Returns authenticated username used for outgoing messages. */
    public String username() {
        return username;
    }

    /** Returns mutable local game state maintained by this client. */
    public State state() {
        return state;
    }

    /** Connects to server and starts receive loop; throws IOException on socket setup failure. */
    public synchronized void connect(String host, int port) throws IOException {
        if (connected) {
            throw new IllegalStateException("Client already connected");
        }
        Socket socket = new Socket(host, port);
        this.socket = socket;
        this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        this.connected = true;

        this.receiveThread = new Thread(this::receiveLoop, "lan-client-receive-" + username);
        this.receiveThread.setDaemon(true);
        this.receiveThread.start();
    }

    /** Disconnects from server and releases socket resources. */
    public synchronized void disconnect() {
        connected = false;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        socket = null;
        reader = null;
        writer = null;
        receiveThread = null;
    }

    /** Returns true when the client is currently connected. */
    public boolean isConnected() {
        return connected;
    }

    /** Sets callback invoked for each processed incoming event. */
    public void setOnEventReceived(@Nullable Consumer<Event> onEventReceived) {
        this.onEventReceived = onEventReceived;
    }

    /** Sends one event to server or throws IllegalStateException on connection/write failures. */
    public synchronized void send(Event event) {
        requireConnected();
        BufferedWriter activeWriter = writer;
        if (activeWriter == null) {
            throw new IllegalStateException("Client is not connected");
        }
        try {
            String json = LanJsonProtocol.writeClientMessage(username, event);
            System.out.println("[LanClient] SENT: " + json);
            activeWriter.write(json);
            activeWriter.newLine();
            activeWriter.flush();
        } catch (IOException e) {
            disconnect();
            throw new IllegalStateException(
                    "Failed to send event " + event.getClass().getSimpleName() + ": " + e.getClass().getSimpleName() + " - " + e.getMessage(),
                    e
            );
        }
    }

    /** Sends a join-room request for the specified user identity. */
    public void joinRoom(User user) {
        send(new Event.JoinRoom(user));
    }

    /** Sends a request to remove a player by username. */
    public void removePlayer(String usernameToRemove) {
        send(new Event.RemovePlayer(usernameToRemove));
    }

    /** Sends an edit-settings request for room configuration changes. */
    public void editSettings(RoomSettings settings) {
        send(new Event.EditSettings(settings));
    }

    /** Sends readiness announcement for this client username. */
    public void announceReady() {
        Event event = new Event.AnnounceReady(username, true);
        send(event);
    }

    /** Returns local socket IP address or 0.0.0.0 when disconnected. */
    public String localIpAddress() {
        Socket activeSocket = socket;
        if (activeSocket == null) {
            return "0.0.0.0";
        }
        return activeSocket.getLocalAddress().getHostAddress();
    }

    /** Sends draw-from-deck action for the specified player id. */
    public void draw(int playerId) {
        send(new Event.Draw(playerId, null));
    }

    /** Sends draw-from-discard action for the specified player id. */
    public void drawFromDiscard(int playerId) {
        send(new Event.DrawFromDiscard(playerId));
    }

    /** Sends discard action for the specified player id and card. */
    public void discard(int playerId, Card card) {
        send(new Event.Discard(playerId, card));
    }

    /** Sends meld action containing one or more meld groups for the specified player id. */
    public void meld(int playerId, Card[][] melds) {
        send(new Event.Meld(playerId, melds));
    }

    /** Sends add-to-meld action for one card into an existing meld. */
    public void addToMeld(int playerId, int meldId, Card card) {
        send(new Event.AddToMeld(playerId, meldId, card));
    }

    /** Sends a non-system chat message from this client username. */
    public void sendChatMessage(String message) {
        send(new Event.ChatMessage(username, message, false));
    }

    /** Applies an incoming event to local state and returns the processed event. */
    public Event receive(Event event) {
        return state.processEvent(event);
    }

    private void receiveLoop() {
        try {
            String line;
            while (connected && reader != null && (line = reader.readLine()) != null) {
                Event event = LanJsonProtocol.readEvent(line);
                Event processed = receive(event);
                Consumer<Event> callback = onEventReceived;
                if (callback != null) {
                    callback.accept(processed);
                }
            }
        } catch (IOException e) {
            System.err.println("[LanClient] Receive loop stopped: " + e.getClass().getSimpleName() + " - " + e.getMessage());
        } catch (RuntimeException e) {
            System.err.println("[LanClient] Receive loop failed: " + e.getClass().getSimpleName() + " - " + e.getMessage());
        } finally {
            disconnect();
        }
    }

    private void requireConnected() {
        if (!connected || writer == null) {
            throw new IllegalStateException("Client is not connected");
        }
    }
}
