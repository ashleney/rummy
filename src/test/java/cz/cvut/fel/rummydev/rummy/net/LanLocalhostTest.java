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

    private static User user(String username, String ip) {
        return new User(username, ip);
    }

    @Test
    void serverSendsInitialRoomAnnouncementOnClientConnect() throws Exception {
        int port = findAvailablePort();
        LanServer server = new LanServer(new Game(4));
        LanClient client = new LanClient("Alice", new State("Alice"));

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
        LanClient clientA = new LanClient("Alice", new State("Alice"));
        LanClient clientB = new LanClient("Bob", new State("Bob"));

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

            clientA.send(new Event.JoinRoom(user("Alice", "127.0.0.1")));
            clientB.send(new Event.JoinRoom(user("Bob", "127.0.0.1")));

            assertTrue(bothSeeTwoPlayersLatch.await(3, TimeUnit.SECONDS), "Both clients should see two players");
            assertEquals(2, server.game().getRoomPlayers().size());
        } finally {
            clientA.disconnect();
            clientB.disconnect();
            server.stop();
        }
    }

    @Test
    void serverRejectsJoinWithMismatchedSenderUsername() throws Exception {
        int port = findAvailablePort();
        LanServer server = new LanServer(new Game(4));
        LanClient client = new LanClient("Alice", new State("Alice"));

        CountDownLatch rejectedLatch = new CountDownLatch(1);

        try {
            server.start(port);
            client.setOnEventReceived(event -> {
                if (event instanceof Event.InvalidEventRejected) {
                    rejectedLatch.countDown();
                }
            });
            client.connect("127.0.0.1", port);

            // Intentionally mismatched payload username: sender is Alice, JoinRoom says WrongUser.
            client.send(new Event.JoinRoom(user("WrongUser", "127.0.0.1")));

            assertTrue(rejectedLatch.await(3, TimeUnit.SECONDS), "Expected InvalidEventRejected for mismatched sender username");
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
