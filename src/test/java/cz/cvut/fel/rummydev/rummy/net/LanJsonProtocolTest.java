package cz.cvut.fel.rummydev.rummy.net;

import cz.cvut.fel.rummydev.rummy.core.Event;
import cz.cvut.fel.rummydev.rummy.core.RoomSettings;
import cz.cvut.fel.rummydev.rummy.core.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class LanJsonProtocolTest {

    @Test
    void clientMessageRoundTripPreservesSenderAndJoinPayload() throws Exception {
        User host = new User("Host", "192.168.0.10");

        String json = LanJsonProtocol.writeClientMessage("Host", new Event.JoinRoom(host));
        LanJsonProtocol.ClientMessage decoded = LanJsonProtocol.readClientMessage(json);

        assertEquals("Host", decoded.senderUsername());
        Event.JoinRoom join = assertInstanceOf(Event.JoinRoom.class, decoded.event());
        assertEquals(host, join.user());
    }

    @Test
    void eventRoundTripPreservesAnnounceRoomPayload() throws Exception {
        User[] users = new User[] { new User("Alice", "192.168.0.11"), new User("Bob", "192.168.0.12") };
        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, 123);
        Event.AnnounceRoom original = new Event.AnnounceRoom(users, 4, null, settings);

        String json = LanJsonProtocol.writeEvent(original);
        Event decoded = LanJsonProtocol.readEvent(json);

        Event.AnnounceRoom announce = assertInstanceOf(Event.AnnounceRoom.class, decoded);
        assertEquals(4, announce.maxPlayers());
        assertEquals(2, announce.players().length);
        assertEquals("Alice", announce.players()[0].username());
        assertEquals("Bob", announce.players()[1].username());
        assertEquals(settings, announce.settings());
    }
}
