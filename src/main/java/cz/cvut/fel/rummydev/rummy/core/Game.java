package cz.cvut.fel.rummydev.rummy.core;


import cz.cvut.fel.rummydev.rummy.core.player.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.jetbrains.annotations.Nullable;

/// Server-side game controller. Manages pre-game lobby and in-game state.
public class Game {
    /** Result of processing one network action with routed events and rebroadcast hint. */
    public record NetworkUpdate(Map<String, List<Event>> eventsByUser, boolean shouldRebroadcastRoom) {
    }

    private ArrayList<User> roomPlayers;
    private final int maxPlayers;
    private RoomSettings roomSettings;
    private boolean gameInProgress;
    private @Nullable String roomOwnerUsername;
    private java.util.Set<String> readyPlayers;

    protected State state;
    protected ArrayList<Event> log;

    /** Creates a server-side game controller for a room with the given max player count. */
    public Game(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        this.roomPlayers = new ArrayList<>();
        this.roomSettings = null;
        this.gameInProgress = false;
        this.state = new State(null);
        this.log = new ArrayList<>();
        this.roomOwnerUsername = null;
        this.readyPlayers = new java.util.HashSet<>();
    }

    /** Processes one network event and returns routed user events plus room rebroadcast hint. */
    public synchronized NetworkUpdate processNetworkEvent(String senderUsername, Event event) {
        Map<String, List<Event>> events;
        boolean shouldRebroadcastRoom = false;

        if (event instanceof Event.JoinRoom joinEvent) {
            if (!joinEvent.user().username().equals(senderUsername)) {
                events = invalidFor(senderUsername, "Join username does not match sender");
            } else {
                events = playerJoinRoom(joinEvent.user());
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
        } else if (event instanceof Event.RemovePlayer removePlayerEvent) {
            events = playerRemovePlayer(removePlayerEvent.username(), senderUsername);
            shouldRebroadcastRoom = hasRoomAnnouncement(events);
        } else if (event instanceof Event.EditSettings editSettingsEvent) {
            events = editSettings(senderUsername, editSettingsEvent.settings());
            shouldRebroadcastRoom = hasRoomAnnouncement(events);
        } else if (event instanceof Event.AnnounceReady readyEvent) {
            if (!readyEvent.username().equals(senderUsername)) {
                events = invalidFor(senderUsername, "Ready username does not match sender");
            } else {
                events = announceReady(senderUsername);
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
        } else if (event instanceof Event.ChatMessage chatMessage) {
            events = processChatMessage(senderUsername, chatMessage);
        } else {
            events = processClientEvent(senderUsername, event);
        }

        return new NetworkUpdate(events, shouldRebroadcastRoom);
    }

    /** Processes disconnection for a known user and returns resulting routed updates. */
    public synchronized NetworkUpdate processClientDisconnected(String username) {
        boolean knownPlayer = roomPlayers.stream().anyMatch(player -> player.username().equals(username));
        if (!knownPlayer) {
            return new NetworkUpdate(Collections.emptyMap(), false);
        }

        Map<String, List<Event>> events = playerRemovePlayer(username, username);
        return new NetworkUpdate(events, hasRoomAnnouncement(events));
    }

    private static Map<String, List<Event>> invalidFor(String username, String reason) {
        Map<String, List<Event>> events = new HashMap<>();
        addForUser(events, username, new Event.InvalidEventRejected(reason));
        addForUser(events, username, new Event.ChatMessage("SYSTEM", reason, true));
        return events;
    }

    private Map<String, List<Event>> processChatMessage(String senderUsername, Event.ChatMessage chatMessage) {
        if (!senderUsername.equals(chatMessage.senderUsername())) {
            return invalidFor(senderUsername, "Chat sender does not match authenticated user");
        }
        if (chatMessage.system()) {
            return invalidFor(senderUsername, "Clients cannot send system chat messages");
        }
        String trimmed = chatMessage.message() == null ? "" : chatMessage.message().trim();
        if (trimmed.isEmpty()) {
            return invalidFor(senderUsername, "Chat message cannot be empty");
        }
        if (trimmed.length() > 500) {
            return invalidFor(senderUsername, "Chat message too long (max 500 characters)");
        }

        Map<String, List<Event>> events = new HashMap<>();
        Event.ChatMessage outgoing = new Event.ChatMessage(senderUsername, trimmed, false);
        addForAllRoomPlayers(events, outgoing);
        return events;
    }

    private static void addForUser(Map<String, List<Event>> events, String username, Event event) {
        events.computeIfAbsent(username, ignored -> new ArrayList<>()).add(event);
    }

    private void addForAllRoomPlayers(Map<String, List<Event>> events, Event event) {
        for (User player : roomPlayers) {
            addForUser(events, player.username(), event);
        }
    }

    private static boolean hasRoomAnnouncement(Map<String, List<Event>> eventsByUser) {
        for (List<Event> events : eventsByUser.values()) {
            for (Event event : events) {
                if (event instanceof Event.AnnounceRoom) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Handles room join request and returns events to broadcast to affected clients. */
    public Map<String, List<Event>> playerJoinRoom(User user) {
        Map<String, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot join mid-game
            addForUser(events, user.username(), new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }
        
        if (isFull()) {
            addForUser(events, user.username(), new Event.InvalidEventRejected("Room is full"));
            return events;
        }
        
        // Add player to room
        boolean alreadyJoined = roomPlayers.stream().anyMatch(p -> p.username().equals(user.username()));
        if (!alreadyJoined) {
            roomPlayers.add(user);
            // First player becomes room owner
            if (roomOwnerUsername == null) {
                roomOwnerUsername = user.username();
            }
            // Clear readiness when player joins
            readyPlayers.clear();
        }
        
        // Announce updated room to all players (including new one)
        addForAllRoomPlayers(events, new Event.AnnounceRoom(roomPlayers.toArray(new User[0]), maxPlayers, null, roomSettings));
        
        return events;
    }

    /** Handles player removal request and returns events to broadcast to affected clients. */
    public Map<String, List<Event>> playerRemovePlayer(String username, String requesterUsername) {
        Map<String, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot leave mid-game (could add forfeit logic here)
            addForUser(events, username, new Event.InvalidEventRejected("Cannot leave mid-game"));
            return events;
        }

        // Check permissions: only the player themselves or room owner can remove
        if (!requesterUsername.equals(username) && !requesterUsername.equals(roomOwnerUsername)) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Only player or room owner can remove"));
            return events;
        }
        
        roomPlayers.removeIf(p -> p.username().equals(username));
        readyPlayers.remove(username);

        // If owner left, next player becomes owner
        if (username.equals(roomOwnerUsername) && !roomPlayers.isEmpty()) {
            roomOwnerUsername = roomPlayers.get(0).username();
        }
        
        // Announce updated room to all remaining players
        addForAllRoomPlayers(events, new Event.AnnounceRoom(roomPlayers.toArray(new User[0]), maxPlayers, null, roomSettings));
        
        return events;
    }

    /** Handles room settings edit request and returns events to broadcast to affected clients. */
    public Map<String, List<Event>> editSettings(String requesterUsername, RoomSettings newSettings) {
        Map<String, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Cannot edit settings during game"));
            return events;
        }

        // Check permissions: only room owner can edit settings
        if (!requesterUsername.equals(roomOwnerUsername)) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Only room owner can edit settings"));
            return events;
        }

        this.roomSettings = newSettings;
        // Clear readiness when settings change
        readyPlayers.clear();

        // Announce updated room to all players
        addForAllRoomPlayers(events, new Event.AnnounceRoom(roomPlayers.toArray(new User[0]), maxPlayers, null, roomSettings));

        return events;
    }

    /** Handles ready announcement and may auto-start the game when all players are ready. */
    public Map<String, List<Event>> announceReady(String username) {
        Map<String, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            addForUser(events, username, new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }

        if (roomSettings == null) {
            addForUser(events, username, new Event.InvalidEventRejected("Settings not configured"));
            return events;
        }

        readyPlayers.add(username);

        // Broadcast ready status to all
        addForAllRoomPlayers(events, new Event.AnnounceReady(username, true));

        // Check if all players are ready
        if (readyPlayers.size() == roomPlayers.size() && roomPlayers.size() >= 2) {
            // Auto-start game
            int effectiveSeed = roomSettings.seed() != null ? roomSettings.seed() : ThreadLocalRandom.current().nextInt();
            Deck deck = new Deck(roomSettings.deckCount(), roomSettings.jokerCount(), effectiveSeed);
            Map<String, List<Event>> startEvents = startGame(roomSettings, deck);
            // Merge start events into current events map
            for (Map.Entry<String, List<Event>> entry : startEvents.entrySet()) {
                events.putIfAbsent(entry.getKey(), new ArrayList<>());
                events.get(entry.getKey()).addAll(entry.getValue());
            }
        }

        return events;
    }

    /** Returns true when the room already reached max player capacity. */
    public boolean isFull() {
        return roomPlayers.size() >= maxPlayers;
    }

    /** Returns players currently present in the room lobby. */
    public ArrayList<User> getRoomPlayers() {
        return roomPlayers;
    }

    /** Returns configured room capacity. */
    public int getMaxPlayers() {
        return maxPlayers;
    }

    /** Returns room settings used when starting the game. */
    public RoomSettings getRoomSettings() {
        return roomSettings;
    }

    /** Sets room settings used when starting the game. */
    public void setRoomSettings(RoomSettings settings) {
        this.roomSettings = settings;
    }

    /** Starts a game and returns routed start events; throws IllegalStateException if lobby is invalid. */
    public Map<String, List<Event>> startGame(RoomSettings settings, Deck deck) {
        Map<String, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            throw new IllegalStateException("Game already in progress");
        }
        
        if (roomPlayers.size() < 2) {
            throw new IllegalStateException("Must have at least 2 players");
        }
        
        this.roomSettings = settings;
        this.gameInProgress = true;
        
        // Create Start event
        User[] users = roomPlayers.toArray(new User[0]);
        Event.Start startEvent = new Event.Start(users, settings);
        log.add(startEvent);
        
        // Initialize state with Start event
        state.processEvent(startEvent);
        
        // Send Start event to all players
        for (int playerId = 0; playerId < users.length; playerId++) {
            User user = users[playerId];
            events.putIfAbsent(user.username(), new ArrayList<>());
            events.get(user.username()).add(Event.anonymize(startEvent, playerId));
        }
        
        // Create initial draw for each player
        Card[][] initialDraw = dealInitialCards(deck, users.length, settings.cardsPerPlayer());
        Event.StartRound startRoundEvent = new Event.StartRound(initialDraw, 0);
        log.add(startRoundEvent);
        
        // Initialize state with StartRound event
        state.processEvent(startRoundEvent);
        
        // Send anonymized StartRound to each player
        for (Player player : state.players) {
            String username = player.user().username();
            events.get(username).add(Event.anonymize(startRoundEvent, player.playerId()));
            events.get(username).add(new Event.ChatMessage("SYSTEM", "Round started.", true));
        }
        
        return events;
    }

    /// Deal initial cards to players from the deck
    private Card[][] dealInitialCards(Deck deck, int playerCount, int cardsPerPlayer) {
        Card[][] initialDraw = new Card[playerCount][cardsPerPlayer];
        for (int playerId = 0; playerId < playerCount; playerId++) {
            for (int i = 0; i < cardsPerPlayer; i++) {
                initialDraw[playerId][i] = deck.draw();
            }
        }
        return initialDraw;
    }

    /** Returns processed game event log in insertion order. */
    public ArrayList<Event> log() {
        return log;
    }


    /** Processes an in-game client event and returns per-user routed responses. */
    public Map<String, List<Event>> processClientEvent(String username, Event abstractEvent) {
        Map<String, List<Event>> events = new HashMap<>();
        
        // Reject server-generated events
        if (abstractEvent instanceof Event.Start 
                || abstractEvent instanceof Event.StartRound 
                || abstractEvent instanceof Event.AnnounceRoom
                || abstractEvent instanceof Event.JoinRoom
                || abstractEvent instanceof Event.RemovePlayer
                || abstractEvent instanceof Event.EditSettings
                || abstractEvent instanceof Event.AnnounceReady
                || abstractEvent instanceof Event.EndRound
                || abstractEvent instanceof Event.End) {
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Clients cannot send this event type"));
            return events;
        }
        
        if (!gameInProgress || state.players == null) {
            addForUser(events, username, new Event.InvalidEventRejected("Game not in progress"));
            return events;
        }
        
        // Initialize events map for all players
        for (Player player : state.players) {
            events.computeIfAbsent(player.user().username(), ignored -> new ArrayList<>());
        }

        String invalidReason = state.invalidReason(abstractEvent);
        if (invalidReason != null) {
            events.get(username).add(new Event.InvalidEventRejected(invalidReason));
            events.get(username).add(new Event.ChatMessage("SYSTEM", invalidReason, true));
            return events;
        }

        Event modifiedEvent;
        try {
            modifiedEvent = state.processEvent(abstractEvent);
        } catch (RuntimeException e) {
            String reason = e.getMessage() == null
                    ? "Event processing failed: " + e.getClass().getSimpleName()
                    : e.getMessage();
            events.get(username).add(new Event.InvalidEventRejected(reason));
            events.get(username).add(new Event.ChatMessage("SYSTEM", reason, true));
            return events;
        }
        log.add(modifiedEvent);
        
        // Send anonymized event to all players
        for (Player player : state.players) {
            events.get(player.user().username()).add(Event.anonymize(modifiedEvent, player.playerId()));
        }

        // Check for round end
        for (Player p : state.players) {
            if (state.playerWon(p.playerId())) {
                Event.EndRound endRoundEvent = new Event.EndRound(String.format("Player %d won", p.playerId()));
                log.add(endRoundEvent);
                for (Player player : state.players) {
                    events.get(player.user().username()).add(endRoundEvent);
                    events.get(player.user().username()).add(new Event.ChatMessage("SYSTEM", "Round ended: " + endRoundEvent.reason(), true));
                }
                gameInProgress = false;
                break;
            }
        }

        if (state.deckEmpty()) {
            Event.EndRound endRoundEvent = new Event.EndRound("Deck exhausted");
            log.add(endRoundEvent);
            for (Player player : state.players) {
                events.get(player.user().username()).add(endRoundEvent);
                events.get(player.user().username()).add(new Event.ChatMessage("SYSTEM", "Round ended: " + endRoundEvent.reason(), true));
            }
            gameInProgress = false;
        }

        return events;
    }
}
