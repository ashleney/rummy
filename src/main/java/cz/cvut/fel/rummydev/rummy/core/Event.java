package cz.cvut.fel.rummydev.rummy.core;

/// Game Events.
/// When sending events to clients, fields like cards and seed may be hidden.
public sealed interface Event {
    record Start(User[] users, RoomSettings settings) implements Event {}
    record StartRound (Card[][] initialDraw, int dealerId) implements Event {}
    record Draw(int playerId, Card card) implements Event {}
    record DrawFromDiscard(int playerId) implements Event {}
    record Discard(int playerId, Card card) implements Event {}
    record Meld(int playerId, Card[] cards) implements Event {}
    record AddToMeld(int playerId, int meldId, Card card) implements Event {}
    record EndRound(String reason) implements Event {}
    record End() implements Event {}
}
