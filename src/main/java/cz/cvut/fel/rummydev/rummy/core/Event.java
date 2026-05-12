package cz.cvut.fel.rummydev.rummy.core;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/// Game Events.
/// When sending events to clients, fields like cards and seed may be hidden.
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "eventType")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Event.AnnounceRoom.class, name = "AnnounceRoom"),
    @JsonSubTypes.Type(value = Event.JoinRoom.class, name = "JoinRoom"),
    @JsonSubTypes.Type(value = Event.AddBot.class, name = "AddBot"),
    @JsonSubTypes.Type(value = Event.RemovePlayer.class, name = "RemovePlayer"),
    @JsonSubTypes.Type(value = Event.EditSettings.class, name = "EditSettings"),
    @JsonSubTypes.Type(value = Event.AnnounceReady.class, name = "AnnounceReady"),
    @JsonSubTypes.Type(value = Event.Start.class, name = "Start"),
    @JsonSubTypes.Type(value = Event.StartRound.class, name = "StartRound"),
    @JsonSubTypes.Type(value = Event.Draw.class, name = "Draw"),
    @JsonSubTypes.Type(value = Event.DrawFromDiscard.class, name = "DrawFromDiscard"),
    @JsonSubTypes.Type(value = Event.Discard.class, name = "Discard"),
    @JsonSubTypes.Type(value = Event.Meld.class, name = "Meld"),
    @JsonSubTypes.Type(value = Event.AddToMeld.class, name = "AddToMeld"),
    @JsonSubTypes.Type(value = Event.ChatMessage.class, name = "ChatMessage"),
    @JsonSubTypes.Type(value = Event.EndRound.class, name = "EndRound"),
    @JsonSubTypes.Type(value = Event.End.class, name = "End"),
    @JsonSubTypes.Type(value = Event.InvalidEventRejected.class, name = "InvalidEventRejected")
})
public sealed interface Event {
    ObjectMapper MAPPER = new ObjectMapper();

    /// Room announced to LAN, sent by server. Contains current players and settings.
    record AnnounceRoom(User[] players, int maxPlayers, @Nullable Integer serverPort, @Nullable RoomSettings settings, @Nullable java.util.Set<String> readyPlayers) implements Event {}
    /// Player requested to join a room, sent by client.
    record JoinRoom(User user) implements Event {}
    /// Room owner requested to add a bot player, sent by client.
    record AddBot() implements Event {}
    /// Remove a player from the room, sent by client. Only the player themselves or room owner can send this.
    record RemovePlayer(String username) implements Event {}
    /// Room owner requested to edit room settings, sent by client. Only the room owner can send this.
    record EditSettings(RoomSettings settings) implements Event {}
    /// Player announced they are ready to start, sent by client.
    record AnnounceReady(String username, boolean ready) implements Event {}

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
        /** Returns all cards from all meld groups flattened into one array. */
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
    /// Chat message from a player or system notice from server.
    record ChatMessage(String senderUsername, String message, boolean system) implements Event {}
    /// Round ended with a victory or exhaustive draw, sent by server.
    record EndRound(String reason) implements Event {}
    /// Game ended after the last round, sent by server.
    record End() implements Event {}
    /// Last event from a player was invalid and had to be rejected, sent by server to only one client.
    record InvalidEventRejected(String reason) implements Event {}

    /// Client message wrapper for LAN transport.
    record ClientMessage(String senderUsername, Event event) {}

    public static String writeClientMessage(String senderUsername, Event event) throws IOException {
        return MAPPER.writeValueAsString(new ClientMessage(senderUsername, event));
    }

    public static ClientMessage readClientMessage(String json) throws IOException {
        return MAPPER.readValue(json, ClientMessage.class);
    }

    public static String write(Event event) throws IOException {
        return MAPPER.writeValueAsString(event);
    }

    public static Event read(String json) throws IOException {
        return MAPPER.readValue(json, Event.class);
    }

    /** Returns an event view with hidden information redacted for the specified player. */
    public static Event anonymize(Event abstractEvent, int playerId) {
        return switch (abstractEvent) {
            case AnnounceRoom event -> event;
            case JoinRoom event -> event;
            case AddBot event -> event;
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
            case ChatMessage event -> event;
            default -> abstractEvent;
        };
    }
}
