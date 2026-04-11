package cz.cvut.fel.rummydev.rummy.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Test for Game - server-side game controller with room and game management.
 * Uses minimal settings (ITALIAN_RAMINO, 1 round, fixed seed).
 */
class GameTest {

    private static User user(String username, String ip) {
        return new User(username, ip);
    }

    @Test
    void gameManagesRoomAndPlayers() {
        Game game = new Game(2);

        // Initially room is empty
        assertTrue(game.getRoomPlayers().isEmpty());
        assertFalse(game.isFull());

        // Player joins
        User player1 = user("PlayerA", "192.168.0.10");
        Map<String, List<Event>> joinEvents1 = game.playerJoinRoom(player1);
        assertTrue(joinEvents1.containsKey("PlayerA"));
        assertTrue(joinEvents1.get("PlayerA").stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertEquals(1, game.getRoomPlayers().size());

        // Second player joins
        User player2 = user("PlayerB", "192.168.0.20");
        Map<String, List<Event>> joinEvents2 = game.playerJoinRoom(player2);
        assertTrue(joinEvents2.get("PlayerA").stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertTrue(joinEvents2.get("PlayerB").stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertTrue(game.isFull());

        // Third player cannot join (room is full)
        User player3 = user("PlayerC", "192.168.0.30");
        Map<String, List<Event>> joinEvents3 = game.playerJoinRoom(player3);
        assertTrue(joinEvents3.get("PlayerC").stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));
        assertEquals(2, game.getRoomPlayers().size());

        // Player leaves
        Map<String, List<Event>> leaveEvents = game.playerRemovePlayer("PlayerB", "PlayerB");
        assertTrue(leaveEvents.get("PlayerA").stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertEquals(1, game.getRoomPlayers().size());
        assertFalse(game.isFull());
    }

    @Test
    void gameStartsGameAndInitializes() {
        Game game = new Game(2);

        // Add players
        User player1 = user("PlayerA", "192.168.0.10");
        User player2 = user("PlayerB", "192.168.0.20");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        // Start game
        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        
        Map<String, List<Event>> startEvents = game.startGame(settings, deck);
        assertTrue(startEvents.containsKey("PlayerA"));
        assertTrue(startEvents.containsKey("PlayerB"));
        assertTrue(startEvents.get("PlayerA").stream().anyMatch(e -> e instanceof Event.Start));
        assertTrue(startEvents.get("PlayerA").stream().anyMatch(e -> e instanceof Event.StartRound));
        Event.Start startForPlayerA = assertInstanceOf(Event.Start.class,
            startEvents.get("PlayerA").stream().filter(e -> e instanceof Event.Start).findFirst().orElseThrow());
        Event.Start startForPlayerB = assertInstanceOf(Event.Start.class,
            startEvents.get("PlayerB").stream().filter(e -> e instanceof Event.Start).findFirst().orElseThrow());
        assertNull(startForPlayerA.settings().seed());
        assertNull(startForPlayerB.settings().seed());
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.Start));
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.StartRound));
    }

    @Test
    void gameProcessesClientEvents() {
        Game game = new Game(2);

        // Setup
        User player1 = user("PlayerA", "192.168.0.10");
        User player2 = user("PlayerB", "192.168.0.20");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        game.startGame(settings, deck);

        // Process Draw event from player 0
        Map<String, List<Event>> drawEvents = game.processClientEvent("PlayerA", new Event.Draw(0, null));
        assertTrue(drawEvents.get("PlayerA").stream().anyMatch(e -> e instanceof Event.Draw));
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.Draw));

        // Process Discard event to end player 0's turn
        Card discardCard = new Card(Card.Suit.HEARTS, Card.Rank.SEVEN);
        Map<String, List<Event>> discardEvents = game.processClientEvent("PlayerA", new Event.Discard(0, discardCard));
        assertTrue(discardEvents.get("PlayerA").stream().anyMatch(e -> e instanceof Event.Discard));

        // Process DrawFromDiscard from player 1
        Map<String, List<Event>> drawFromDiscardEvents = game.processClientEvent("PlayerB", new Event.DrawFromDiscard(1));
        assertTrue(drawFromDiscardEvents.get("PlayerB").stream().anyMatch(e -> e instanceof Event.DrawFromDiscard));
    }

    @Test
    void gameRejectsServerEventsFromClients() {
        Game game = new Game(2);

        // Add players and start
        User player1 = user("PlayerA", "192.168.0.10");
        User player2 = user("PlayerB", "192.168.0.20");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        game.startGame(settings, deck);

        // Clients cannot send Start events
        User[] users = {player1, player2};
        Map<String, List<Event>> invalidStart = game.processClientEvent("PlayerA", new Event.Start(users, settings));
        assertTrue(invalidStart.get("PlayerA").stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));

        // Clients cannot send StartRound events  
        Card[][] initialDraw = new Card[2][7];
        Map<String, List<Event>> invalidStartRound = game.processClientEvent("PlayerA", new Event.StartRound(initialDraw, 0));
        assertTrue(invalidStartRound.get("PlayerA").stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));

        // Clients cannot send room events
        Map<String, List<Event>> invalidJoin = game.processClientEvent("PlayerA", new Event.JoinRoom(player1));
        assertTrue(invalidJoin.get("PlayerA").stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));
    }
}
