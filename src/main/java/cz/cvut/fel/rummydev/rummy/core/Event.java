package cz.cvut.fel.rummydev.rummy.core;

import org.jetbrains.annotations.Nullable;

/// Game Events.
/// When sending events to clients, fields like cards and seed may be hidden.
public sealed interface Event {
    /// Room announced to LAN, sent by server. Contains current players and settings.
    record AnnounceRoom(User[] players, int maxPlayers, @Nullable RoomSettings settings) implements Event {}
    /// Player requested to join a room, sent by client.
    record JoinRoom(User user) implements Event {}
    /// Remove a player from the room, sent by client. Only the player themselves or room owner can send this.
    record RemovePlayer(int userId) implements Event {}
    /// Room owner requested to edit room settings, sent by client. Only the room owner can send this.
    record EditSettings(RoomSettings settings) implements Event {}
    /// Player announced they are ready to start, sent by client.
    record AnnounceReady(int userId) implements Event {}

    /// Game started, sent by server.
    /// settings.seed will be null for all clients
    record Start(User[] users, RoomSettings settings) implements Event {}
    /// Round started, sent by server.
    /// Card\[playerId] will be empty unless sent from server to playerId.
    record StartRound (Card[][] initialDraw, int dealerId) implements Event {}
    /// Player chose to draw from the draw pile, sent by client.
    /// card will be null unless the event was sent from server to playerId.
    record Draw(int playerId, @Nullable Card card) implements Event {}
    /// Player chose to draw from the discard pile, sent by client.
    record DrawFromDiscard(int playerId) implements Event {}
    /// Player discarded a card and ended their turn, sent by client.
    record Discard(int playerId, Card card) implements Event {}
    /// Player created a group of melds, sent by client.
    record Meld(int playerId, Card[][] melds) implements Event {
        public Card[] flattenedCards() {
            java.util.ArrayList<Card> allCards = new java.util.ArrayList<>();
            for (Card[] meldGroup : melds) {
                if (meldGroup != null) {
                    allCards.addAll(java.util.List.of(meldGroup));
                }
            }
            return allCards.toArray(new Card[0]);
        }
    }
    /// Player added a card to a meld, sent by client.
    record AddToMeld(int playerId, int meldId, Card card) implements Event {}
    /// Round ended with a victory or exhaustive draw, sent by server.
    record EndRound(String reason) implements Event {}
    /// Game ended after the last round, sent by server.
    record End() implements Event {}
    /// Last event from a player was invalid and had to be rejected, sent by server to only one client.
    record InvalidEventRejected(String reason) implements Event {}

    public static Event anonymize(Event abstractEvent, int playerId) {
        return switch (abstractEvent) {
            case AnnounceRoom event -> event;
            case JoinRoom event -> event;
            case RemovePlayer event -> event;
            case EditSettings event -> event;
            case AnnounceReady event -> event;
            case Start event -> new Start(event.users(), event.settings().hideSeed());
            case StartRound event -> {
                Card[][] initialDraw = new Card[event.initialDraw().length][0];
                initialDraw[playerId] = event.initialDraw()[playerId];
                yield new StartRound(initialDraw, event.dealerId());
            }
            case Draw event -> event.playerId() == playerId ? event : new Draw(event.playerId(), null);
            default -> abstractEvent;
        };
    }
}
