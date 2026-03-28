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

    @Test
    void gameManagesRoomAndPlayers() {
        Game game = new Game(2);

        // Initially room is empty
        assertTrue(game.getRoomPlayers().isEmpty());
        assertFalse(game.isFull());

        // Player joins
        User player1 = new User(100, "PlayerA");
        Map<Integer, List<Event>> joinEvents1 = game.playerJoinRoom(player1);
        assertTrue(joinEvents1.containsKey(100));
        assertTrue(joinEvents1.get(100).stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertEquals(1, game.getRoomPlayers().size());

        // Second player joins
        User player2 = new User(200, "PlayerB");
        Map<Integer, List<Event>> joinEvents2 = game.playerJoinRoom(player2);
        assertTrue(joinEvents2.get(100).stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertTrue(joinEvents2.get(200).stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertTrue(game.isFull());

        // Third player cannot join (room is full)
        User player3 = new User(300, "PlayerC");
        Map<Integer, List<Event>> joinEvents3 = game.playerJoinRoom(player3);
        assertTrue(joinEvents3.get(300).stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));
        assertEquals(2, game.getRoomPlayers().size());

        // Player leaves
        Map<Integer, List<Event>> leaveEvents = game.playerRemovePlayer(200, 200);
        assertTrue(leaveEvents.get(100).stream().anyMatch(e -> e instanceof Event.AnnounceRoom));
        assertEquals(1, game.getRoomPlayers().size());
        assertFalse(game.isFull());
    }

    @Test
    void gameStartsGameAndInitializes() {
        Game game = new Game(2);

        // Add players
        User player1 = new User(100, "PlayerA");
        User player2 = new User(200, "PlayerB");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        // Start game
        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        
        Map<Integer, List<Event>> startEvents = game.startGame(settings, deck);
        assertTrue(startEvents.containsKey(100));
        assertTrue(startEvents.containsKey(200));
        assertTrue(startEvents.get(100).stream().anyMatch(e -> e instanceof Event.Start));
        assertTrue(startEvents.get(100).stream().anyMatch(e -> e instanceof Event.StartRound));
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.Start));
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.StartRound));
    }

    @Test
    void gameProcessesClientEvents() {
        Game game = new Game(2);

        // Setup
        User player1 = new User(100, "PlayerA");
        User player2 = new User(200, "PlayerB");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        game.startGame(settings, deck);

        // Process Draw event from player 0
        Map<Integer, List<Event>> drawEvents = game.processClientEvent(100, new Event.Draw(0, null));
        assertTrue(drawEvents.get(100).stream().anyMatch(e -> e instanceof Event.Draw));
        assertTrue(game.log().stream().anyMatch(e -> e instanceof Event.Draw));

        // Process Discard event to end player 0's turn
        Card discardCard = new Card(Card.Suit.HEARTS, Card.Rank.SEVEN);
        Map<Integer, List<Event>> discardEvents = game.processClientEvent(100, new Event.Discard(0, discardCard));
        assertTrue(discardEvents.get(100).stream().anyMatch(e -> e instanceof Event.Discard));

        // Process DrawFromDiscard from player 1
        Map<Integer, List<Event>> drawFromDiscardEvents = game.processClientEvent(200, new Event.DrawFromDiscard(1));
        assertTrue(drawFromDiscardEvents.get(200).stream().anyMatch(e -> e instanceof Event.DrawFromDiscard));
    }

    @Test
    void gameRejectsServerEventsFromClients() {
        Game game = new Game(2);

        // Add players and start
        User player1 = new User(100, "PlayerA");
        User player2 = new User(200, "PlayerB");
        game.playerJoinRoom(player1);
        game.playerJoinRoom(player2);

        RoomSettings settings = RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 42);
        Deck deck = new Deck(settings.deckCount(), settings.jokerCount(), 42);
        game.startGame(settings, deck);

        // Clients cannot send Start events
        User[] users = {player1, player2};
        Map<Integer, List<Event>> invalidStart = game.processClientEvent(100, new Event.Start(users, settings));
        assertTrue(invalidStart.get(100).stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));

        // Clients cannot send StartRound events  
        Card[][] initialDraw = new Card[2][7];
        Map<Integer, List<Event>> invalidStartRound = game.processClientEvent(100, new Event.StartRound(initialDraw, 0));
        assertTrue(invalidStartRound.get(100).stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));

        // Clients cannot send room events
        Map<Integer, List<Event>> invalidJoin = game.processClientEvent(100, new Event.JoinRoom(player1));
        assertTrue(invalidJoin.get(100).stream().anyMatch(e -> e instanceof Event.InvalidEventRejected));
    }
}
