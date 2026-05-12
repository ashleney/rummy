package cz.cvut.fel.rummydev.rummy.net;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.cvut.fel.rummydev.rummy.core.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class LanDiscoveryService {
    private static final Logger LOGGER = LoggerFactory.getLogger(LanDiscoveryService.class);
    private static final int DISCOVERY_PORT = 23173;
    private static final long DEFAULT_TTL_MILLIS = 3500;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ExecutorService listenerExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "lan-discovery-listener");
        thread.setDaemon(true);
        return thread;
    });
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "lan-discovery-scheduler");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<String, LanDiscoveredRoom> discoveredRoomsByKey = new ConcurrentHashMap<>();
    private final long ttlMillis;

    private volatile DatagramSocket listenerSocket;
    private volatile DatagramSocket broadcasterSocket;
    private volatile boolean running;

    /** Creates discovery service with default room time-to-live. */
    public LanDiscoveryService() {
        this(DEFAULT_TTL_MILLIS);
    }

    /** Creates discovery service with a custom room time-to-live in milliseconds. */
    public LanDiscoveryService(long ttlMillis) {
        this.ttlMillis = ttlMillis;
        this.running = false;
    }

    /** Starts listening for room announcements and emits updated room snapshots. */
    public synchronized void startListening(Consumer<List<LanDiscoveredRoom>> onRoomsChanged) {
        if (running) {
            return;
        }
        running = true;
        listenerExecutor.submit(() -> listenLoop(onRoomsChanged));
        scheduler.scheduleAtFixedRate(() -> cleanupExpired(onRoomsChanged), 1, 1, TimeUnit.SECONDS);
    }

    /** Starts periodic broadcasting of this server's room announcement payload. */
    public synchronized void startBroadcasting(IntSupplier serverPortSupplier, Supplier<Event.AnnounceRoom> roomSupplier) {
        if (broadcasterSocket != null && !broadcasterSocket.isClosed()) {
            return;
        }

        try {
            broadcasterSocket = new DatagramSocket();
            broadcasterSocket.setBroadcast(true);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to initialize discovery broadcaster", e);
        }

        scheduler.scheduleAtFixedRate(() -> broadcast(serverPortSupplier, roomSupplier), 0, 1, TimeUnit.SECONDS);
    }

    /** Stops listening/broadcasting, clears discovered rooms, and shuts down executors. */
    public synchronized void stop() {
        running = false;

        DatagramSocket activeListener = listenerSocket;
        if (activeListener != null) {
            activeListener.close();
            listenerSocket = null;
        }

        DatagramSocket activeBroadcaster = broadcasterSocket;
        if (activeBroadcaster != null) {
            activeBroadcaster.close();
            broadcasterSocket = null;
        }

        discoveredRoomsByKey.clear();
        listenerExecutor.shutdownNow();
        scheduler.shutdownNow();
    }

    private void listenLoop(Consumer<List<LanDiscoveredRoom>> onRoomsChanged) {
        try {
            DatagramSocket socket = new DatagramSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(DISCOVERY_PORT));
            listenerSocket = socket;

            while (!socket.isClosed()) {
                byte[] buffer = new byte[8192];
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);

                    String payload = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
                    Event.AnnounceRoom announcement = readAnnouncement(payload);

                    String hostIp = packet.getAddress().getHostAddress();
                    if (hostIp.startsWith("127.")) {
                        continue;
                    }
                    if (announcement.serverPort() == null) {
                        continue;
                    }

                    LanDiscoveredRoom discovered = new LanDiscoveredRoom(
                            hostIp,
                            announcement.serverPort(),
                            announcement.players().length,
                            announcement.maxPlayers(),
                            System.currentTimeMillis()
                    );
                    discoveredRoomsByKey.put(hostIp + ":" + announcement.serverPort(), discovered);
                    onRoomsChanged.accept(snapshotRooms());
                } catch (IOException parseOrReceiveException) {
                    if (running && !socket.isClosed()) {
                        logError("Failed to receive or parse LAN room announcement", parseOrReceiveException);
                    }
                } catch (RuntimeException exception) {
                    logError("Unexpected failure while processing LAN room announcement", exception);
                }
            }
        } catch (IOException bindException) {
            if (running) {
                logError("Failed to start LAN discovery listener", bindException);
            }
        } catch (RuntimeException exception) {
            logError("Unexpected LAN discovery listener failure", exception);
        }
    }

    private void cleanupExpired(Consumer<List<LanDiscoveredRoom>> onRoomsChanged) {
        if (!running) {
            return;
        }

        long now = System.currentTimeMillis();
        boolean changed = discoveredRoomsByKey.entrySet().removeIf(entry -> now - entry.getValue().lastSeenMillis() > ttlMillis);
        if (changed) {
            onRoomsChanged.accept(snapshotRooms());
        }
    }

    private void broadcast(IntSupplier serverPortSupplier, Supplier<Event.AnnounceRoom> roomSupplier) {
        if (!running) {
            return;
        }

        DatagramSocket socket = broadcasterSocket;
        if (socket == null || socket.isClosed()) {
            return;
        }

        try {
            Event.AnnounceRoom room = roomSupplier.get();
            if (room == null) {
                return;
            }

            Event.AnnounceRoom discoveryRoom = new Event.AnnounceRoom(room.players(), room.maxPlayers(), serverPortSupplier.getAsInt(), room.settings(), room.readyPlayers());
            String payload = writeAnnouncement(discoveryRoom);
            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            DatagramPacket broadcastPacket = new DatagramPacket(
                    bytes,
                    bytes.length,
                    InetAddress.getByName("255.255.255.255"),
                    DISCOVERY_PORT
            );
            socket.send(broadcastPacket);
        } catch (IOException exception) {
            logError("Failed to broadcast LAN room announcement", exception);
        } catch (RuntimeException exception) {
            logError("Unexpected LAN broadcast failure", exception);
        }
    }

    private static void logError(String message, Exception exception) {
        LOGGER.error(message, exception);
    }

    private static String writeAnnouncement(Event.AnnounceRoom room) throws IOException {
        return MAPPER.writeValueAsString(room);
    }

    private static Event.AnnounceRoom readAnnouncement(String json) throws IOException {
        return MAPPER.readValue(json, Event.AnnounceRoom.class);
    }

    private ArrayList<LanDiscoveredRoom> snapshotRooms() {
        Map<String, LanDiscoveredRoom> copy = new LinkedHashMap<>(discoveredRoomsByKey);
        ArrayList<LanDiscoveredRoom> rooms = new ArrayList<>(copy.values());
        rooms.sort((left, right) -> {
            int byIp = left.hostIp().compareTo(right.hostIp());
            if (byIp != 0) {
                return byIp;
            }
            return Integer.compare(left.port(), right.port());
        });
        return rooms;
    }
}
