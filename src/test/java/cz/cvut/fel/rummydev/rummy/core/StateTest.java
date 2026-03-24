package cz.cvut.fel.rummydev.rummy.core;

import cz.cvut.fel.rummydev.rummy.core.player.ClosedPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.OpenPlayer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StateTest {

    @Test
    void testStateCreation() {
        State state = new State(null);
        assertNotNull(state);
    }

    @Test
    void testProcessStartAssignsPlayerVisibility() {
        User[] users = new User[] { new User(10, "A"), new User(20, "B") };
        State state = new State(20);

        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 0)));

        assertTrue(state.players[0] instanceof ClosedPlayer);
        assertTrue(state.players[1] instanceof OpenPlayer);
    }

    @Test
    void testProcessStartRoundDealsCards() {
        User[] users = new User[] { new User(10, "A"), new User(20, "B") };
        State state = new State(20);
        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 0)));

        Card[][] initialDraw = new Card[][] {
                { new Card(Card.Suit.HEARTS, Card.Rank.ACE), new Card(Card.Suit.CLUBS, Card.Rank.TWO) },
                { new Card(Card.Suit.SPADES, Card.Rank.THREE), new Card(Card.Suit.DIAMONDS, Card.Rank.FOUR) }
        };

        state.processEvent(new Event.StartRound(initialDraw, 0));

        assertEquals(2, state.players[0].cardCount());
        assertEquals(2, state.players[1].cardCount());
    }
}
