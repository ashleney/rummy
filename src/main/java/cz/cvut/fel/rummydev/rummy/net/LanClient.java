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
    private final int userId;
    private final State state;
    private volatile boolean connected;
    private volatile @Nullable Socket socket;
    private volatile @Nullable BufferedReader reader;
    private volatile @Nullable BufferedWriter writer;
    private volatile @Nullable Thread receiveThread;
    private volatile @Nullable Consumer<Event> onEventReceived;

    public LanClient(int userId, State state) {
        this.userId = userId;
        this.state = state;
        this.connected = false;
    }

    public int userId() {
        return userId;
    }

    public State state() {
        return state;
    }

    public synchronized void connect(String host, int port) throws IOException {
        if (connected) {
            throw new IllegalStateException("Client already connected");
        }
        Socket socket = new Socket(host, port);
        this.socket = socket;
        this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        this.connected = true;

        this.receiveThread = new Thread(this::receiveLoop, "lan-client-receive-" + userId);
        this.receiveThread.setDaemon(true);
        this.receiveThread.start();
    }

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

    public boolean isConnected() {
        return connected;
    }

    public void setOnEventReceived(@Nullable Consumer<Event> onEventReceived) {
        this.onEventReceived = onEventReceived;
    }

    public synchronized void send(Event event) {
        requireConnected();
        BufferedWriter activeWriter = writer;
        if (activeWriter == null) {
            throw new IllegalStateException("Client is not connected");
        }
        try {
            String json = LanJsonProtocol.writeClientMessage(userId, event);
            activeWriter.write(json);
            activeWriter.newLine();
            activeWriter.flush();
        } catch (IOException e) {
            disconnect();
            throw new IllegalStateException("Failed to send event", e);
        }
    }

    public void joinRoom(User user) {
        send(new Event.JoinRoom(user));
    }

    public void removePlayer(int userIdToRemove) {
        send(new Event.RemovePlayer(userIdToRemove));
    }

    public void editSettings(RoomSettings settings) {
        send(new Event.EditSettings(settings));
    }

    public void announceReady() {
        send(new Event.AnnounceReady(userId));
    }

    public void draw(int playerId) {
        send(new Event.Draw(playerId, null));
    }

    public void drawFromDiscard(int playerId) {
        send(new Event.DrawFromDiscard(playerId));
    }

    public void discard(int playerId, Card card) {
        send(new Event.Discard(playerId, card));
    }

    public void meld(int playerId, Card[][] melds) {
        send(new Event.Meld(playerId, melds));
    }

    public void addToMeld(int playerId, int meldId, Card card) {
        send(new Event.AddToMeld(playerId, meldId, card));
    }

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
        } catch (IOException ignored) {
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
