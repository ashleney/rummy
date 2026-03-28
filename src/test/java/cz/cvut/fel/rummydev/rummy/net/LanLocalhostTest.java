package cz.cvut.fel.rummydev.rummy.net;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.Game;
import cz.cvut.fel.rummydev.rummy.core.State;
import cz.cvut.fel.rummydev.rummy.core.User;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LanLocalhostTest {

    @Test
    void serverSendsInitialRoomAnnouncementOnClientConnect() throws Exception {
        int port = findAvailablePort();
        LanServer server = new LanServer(new Game(4));
        LanClient client = new LanClient(100, new State(100));

        CountDownLatch announcementLatch = new CountDownLatch(1);
        AtomicReference<Event.AnnounceRoom> announcement = new AtomicReference<>();

        try {
            server.start(port);
            client.setOnEventReceived(event -> {
                if (event instanceof Event.AnnounceRoom room) {
                    announcement.set(room);
                    announcementLatch.countDown();
                }
            });

            client.connect("127.0.0.1", port);

            assertTrue(announcementLatch.await(3, TimeUnit.SECONDS), "Expected initial room announcement");
            assertNotNull(announcement.get());
            assertEquals(0, announcement.get().players().length);
            assertEquals(4, announcement.get().maxPlayers());
        } finally {
            client.disconnect();
            server.stop();
        }
    }

    @Test
    void joinRoomBroadcastReachesMultipleLocalClients() throws Exception {
        int port = findAvailablePort();
        LanServer server = new LanServer(new Game(4));
        LanClient clientA = new LanClient(100, new State(100));
        LanClient clientB = new LanClient(200, new State(200));

        CountDownLatch bothSeeTwoPlayersLatch = new CountDownLatch(2);

        try {
            server.start(port);

            clientA.setOnEventReceived(event -> {
                if (event instanceof Event.AnnounceRoom room && room.players().length == 2) {
                    bothSeeTwoPlayersLatch.countDown();
                }
            });
            clientB.setOnEventReceived(event -> {
                if (event instanceof Event.AnnounceRoom room && room.players().length == 2) {
                    bothSeeTwoPlayersLatch.countDown();
                }
            });

            clientA.connect("127.0.0.1", port);
            clientB.connect("127.0.0.1", port);

            clientA.joinRoom(new User(100, "Alice"));
            clientB.joinRoom(new User(200, "Bob"));

            assertTrue(bothSeeTwoPlayersLatch.await(3, TimeUnit.SECONDS), "Both clients should see two players");
            assertEquals(2, server.game().getRoomPlayers().size());
        } finally {
            clientA.disconnect();
            clientB.disconnect();
            server.stop();
        }
    }

    @Test
    void serverRejectsJoinWithMismatchedSenderId() throws Exception {
        int port = findAvailablePort();
        LanServer server = new LanServer(new Game(4));
        LanClient client = new LanClient(100, new State(100));

        CountDownLatch rejectedLatch = new CountDownLatch(1);

        try {
            server.start(port);
            client.setOnEventReceived(event -> {
                if (event instanceof Event.InvalidEventRejected) {
                    rejectedLatch.countDown();
                }
            });
            client.connect("127.0.0.1", port);

            // Intentionally mismatched payload user id: sender is 100, JoinRoom says 999.
            client.send(new Event.JoinRoom(new User(999, "WrongUser")));

            assertTrue(rejectedLatch.await(3, TimeUnit.SECONDS), "Expected InvalidEventRejected for mismatched sender id");
        } finally {
            client.disconnect();
            server.stop();
        }
    }

    private static int findAvailablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
