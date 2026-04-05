package cz.cvut.fel.rummydev.rummy.core;

import cz.cvut.fel.rummydev.rummy.core.player.ClosedPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.OpenPlayer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StateTest {

    private static User user(String username, String ip) {
        return new User(username, ip);
    }

    private static State startedRoundState() {
    User[] users = new User[] { user("A", "192.168.0.10"), user("B", "192.168.0.20") };
    State state = new State("A");
        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.ITALIAN_RAMINO, 1, 0)));

    Card[][] initialDraw = new Card[][] {
        {
            new Card(Card.Suit.HEARTS, Card.Rank.THREE),
            new Card(Card.Suit.HEARTS, Card.Rank.FOUR),
            new Card(Card.Suit.HEARTS, Card.Rank.FIVE)
        },
        {
            new Card(Card.Suit.SPADES, Card.Rank.THREE),
            new Card(Card.Suit.DIAMONDS, Card.Rank.FOUR),
            new Card(Card.Suit.CLUBS, Card.Rank.FIVE)
        }
    };
    state.processEvent(new Event.StartRound(initialDraw, 0));
    return state;
    }

    @Test
    void testStateCreation() {
        State state = new State(null);
        assertNotNull(state);
    }

    @Test
    void testProcessStartAssignsPlayerVisibility() {
        User[] users = new User[] { user("A", "192.168.0.10"), user("B", "192.168.0.20") };
        State state = new State("B");

        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, 0)));

        assertTrue(state.players[0] instanceof ClosedPlayer);
        assertTrue(state.players[1] instanceof OpenPlayer);
    }

    @Test
    void testProcessStartRoundDealsCards() {
        User[] users = new User[] { user("A", "192.168.0.10"), user("B", "192.168.0.20") };
        State state = new State("B");
        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, 0)));

        Card[][] initialDraw = new Card[][] {
                { new Card(Card.Suit.HEARTS, Card.Rank.ACE), new Card(Card.Suit.CLUBS, Card.Rank.TWO) },
                { new Card(Card.Suit.SPADES, Card.Rank.THREE), new Card(Card.Suit.DIAMONDS, Card.Rank.FOUR) }
        };

        state.processEvent(new Event.StartRound(initialDraw, 0));

        assertEquals(2, state.players[0].cardCount());
        assertEquals(2, state.players[1].cardCount());
    }

    @Test
    void isValidEventDoesNotMutateStateOnInvalidEvent() {
        State state = startedRoundState();

        int beforeCount = state.players[0].cardCount();
        boolean valid = state.isValidEvent(new Event.Discard(0, new Card(Card.Suit.SPADES, Card.Rank.ACE)));

        assertFalse(valid);
        assertEquals(beforeCount, state.players[0].cardCount());
    }

    @Test
    void allowedActionsForCurrentPlayerBeforeDrawContainsDrawOnly() {
        State state = startedRoundState();

        assertEquals(0, state.currentPlayerId);
        assertTrue(state.allowedActionsForCurrentPlayer().contains(State.PlayerAction.DRAW));
        assertFalse(state.allowedActionsForCurrentPlayer().contains(State.PlayerAction.DISCARD));
    }

    @Test
    void allowedActionsAfterDrawContainsDiscardAndMeld() {
        State state = startedRoundState();

        state.processEvent(new Event.Draw(0, new Card(Card.Suit.HEARTS, Card.Rank.SIX)));

        assertTrue(state.allowedActionsForPlayer(0).contains(State.PlayerAction.DISCARD));
        assertTrue(state.allowedActionsForPlayer(0).contains(State.PlayerAction.MELD));
        assertFalse(state.allowedActionsForPlayer(0).contains(State.PlayerAction.DRAW));
    }

    @Test
    void isValidEventAcceptsCurrentPlayerMeldAfterDraw() {
        State state = startedRoundState();
        state.processEvent(new Event.Draw(0, new Card(Card.Suit.HEARTS, Card.Rank.SIX)));

        boolean valid = state.isValidEvent(new Event.Meld(0, new Card[][] {
            {
                new Card(Card.Suit.HEARTS, Card.Rank.THREE),
                new Card(Card.Suit.HEARTS, Card.Rank.FOUR),
                new Card(Card.Suit.HEARTS, Card.Rank.FIVE)
            }
        }));

        assertTrue(valid);
    }

        @Test
        void isValidEventRequiresInitialMeldPointsWhenConfigured() {
        User[] users = new User[] { user("A", "192.168.0.10"), user("B", "192.168.0.20") };
        State state = new State("A");
        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, 0)));

        Card[][] initialDraw = new Card[][] {
            {
                new Card(Card.Suit.HEARTS, Card.Rank.THREE),
                new Card(Card.Suit.HEARTS, Card.Rank.FOUR),
                new Card(Card.Suit.HEARTS, Card.Rank.FIVE),
                new Card(Card.Suit.CLUBS, Card.Rank.SEVEN)
            },
            {
                new Card(Card.Suit.SPADES, Card.Rank.THREE),
                new Card(Card.Suit.DIAMONDS, Card.Rank.FOUR),
                new Card(Card.Suit.CLUBS, Card.Rank.FIVE),
                new Card(Card.Suit.SPADES, Card.Rank.SIX)
            }
        };
        state.processEvent(new Event.StartRound(initialDraw, 0));
        state.processEvent(new Event.Draw(0, new Card(Card.Suit.CLUBS, Card.Rank.EIGHT)));

        boolean valid = state.isValidEvent(new Event.Meld(0, new Card[][] {
            {
                new Card(Card.Suit.HEARTS, Card.Rank.THREE),
                new Card(Card.Suit.HEARTS, Card.Rank.FOUR),
                new Card(Card.Suit.HEARTS, Card.Rank.FIVE)
            }
        }));

        assertFalse(valid);
        }

        @Test
        void isValidEventAcceptsMultipleMeldGroupsAtOnce() {
        User[] users = new User[] { user("A", "192.168.0.10"), user("B", "192.168.0.20") };
        State state = new State("A");
        state.processEvent(new Event.Start(users, RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 1, 0)));

        Card[][] initialDraw = new Card[][] {
            {
                new Card(Card.Suit.HEARTS, Card.Rank.QUEEN),
                new Card(Card.Suit.HEARTS, Card.Rank.KING),
                new Card(Card.Suit.HEARTS, Card.Rank.ACE),
                new Card(Card.Suit.CLUBS, Card.Rank.KING),
                new Card(Card.Suit.DIAMONDS, Card.Rank.KING),
                new Card(Card.Suit.SPADES, Card.Rank.KING)
            },
            {
                new Card(Card.Suit.SPADES, Card.Rank.THREE),
                new Card(Card.Suit.DIAMONDS, Card.Rank.FOUR),
                new Card(Card.Suit.CLUBS, Card.Rank.FIVE),
                new Card(Card.Suit.SPADES, Card.Rank.SIX),
                new Card(Card.Suit.HEARTS, Card.Rank.SEVEN),
                new Card(Card.Suit.HEARTS, Card.Rank.EIGHT)
            }
        };
        state.processEvent(new Event.StartRound(initialDraw, 0));
        state.processEvent(new Event.Draw(0, new Card(Card.Suit.CLUBS, Card.Rank.TWO)));

        boolean valid = state.isValidEvent(new Event.Meld(0, new Card[][] {
            {
                new Card(Card.Suit.HEARTS, Card.Rank.QUEEN),
                new Card(Card.Suit.HEARTS, Card.Rank.KING),
                new Card(Card.Suit.HEARTS, Card.Rank.ACE)
            },
            {
                new Card(Card.Suit.CLUBS, Card.Rank.KING),
                new Card(Card.Suit.DIAMONDS, Card.Rank.KING),
                new Card(Card.Suit.SPADES, Card.Rank.KING)
            }
        }));

        assertTrue(valid);
        }
}
