package cz.cvut.fel.rummydev.rummy.core;


import cz.cvut.fel.rummydev.rummy.core.player.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

/// Server-side game controller. Manages pre-game lobby and in-game state.
public class Game {
    public record NetworkUpdate(Map<String, List<Event>> eventsByUser, boolean shouldRebroadcastRoom) {
    }

    private List<User> roomPlayers;
    private final int maxPlayers;
    private RoomSettings roomSettings;
    private boolean gameInProgress;
    private @Nullable String roomOwnerUsername;
    private java.util.Set<String> readyPlayers;

    protected State state;
    protected List<Event> log;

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
        } else {
            events = processClientEvent(senderUsername, event);
        }

        return new NetworkUpdate(events, shouldRebroadcastRoom);
    }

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
        events.put(username, new ArrayList<>());
        events.get(username).add(new Event.InvalidEventRejected(reason));
        return events;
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

    /// Get the current room state for LAN broadcasting
    public Event.AnnounceRoom getRoomState() {
        User[] players = roomPlayers.toArray(new User[0]);
        return new Event.AnnounceRoom(players, maxPlayers, null, roomSettings);
    }

    /// Handle a client joining the room. Returns events to broadcast.
    public Map<String, List<Event>> playerJoinRoom(User user) {
        Map<String, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot join mid-game
            events.put(user.username(), new ArrayList<>());
            events.get(user.username()).add(new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }
        
        if (isFull()) {
            events.put(user.username(), new ArrayList<>());
            events.get(user.username()).add(new Event.InvalidEventRejected("Room is full"));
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
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.username(), new ArrayList<>());
            events.get(p.username()).add(announceEvent);
        }
        
        return events;
    }

    /// Handle a client leaving the room. Returns events to broadcast.
    public Map<String, List<Event>> playerRemovePlayer(String username, String requesterUsername) {
        Map<String, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot leave mid-game (could add forfeit logic here)
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Cannot leave mid-game"));
            return events;
        }

        // Check permissions: only the player themselves or room owner can remove
        if (!requesterUsername.equals(username) && !requesterUsername.equals(roomOwnerUsername)) {
            events.put(requesterUsername, new ArrayList<>());
            events.get(requesterUsername).add(new Event.InvalidEventRejected("Only player or room owner can remove"));
            return events;
        }
        
        roomPlayers.removeIf(p -> p.username().equals(username));
        readyPlayers.remove(username);

        // If owner left, next player becomes owner
        if (username.equals(roomOwnerUsername) && !roomPlayers.isEmpty()) {
            roomOwnerUsername = roomPlayers.get(0).username();
        }
        
        // Announce updated room to all remaining players
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.username(), new ArrayList<>());
            events.get(p.username()).add(announceEvent);
        }
        
        return events;
    }

    /// Handle room owner editing settings. Returns events to broadcast.
    public Map<String, List<Event>> editSettings(String requesterUsername, RoomSettings newSettings) {
        Map<String, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            events.put(requesterUsername, new ArrayList<>());
            events.get(requesterUsername).add(new Event.InvalidEventRejected("Cannot edit settings during game"));
            return events;
        }

        // Check permissions: only room owner can edit settings
        if (!requesterUsername.equals(roomOwnerUsername)) {
            events.put(requesterUsername, new ArrayList<>());
            events.get(requesterUsername).add(new Event.InvalidEventRejected("Only room owner can edit settings"));
            return events;
        }

        this.roomSettings = newSettings;
        // Clear readiness when settings change
        readyPlayers.clear();

        // Announce updated room to all players
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.username(), new ArrayList<>());
            events.get(p.username()).add(announceEvent);
        }

        return events;
    }

    /// Handle player announcing ready. Auto-starts game if all are ready.
    public Map<String, List<Event>> announceReady(String username) {
        Map<String, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }

        if (roomSettings == null) {
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Settings not configured"));
            return events;
        }

        readyPlayers.add(username);

        // Broadcast ready status to all
        for (User p : roomPlayers) {
            events.putIfAbsent(p.username(), new ArrayList<>());
            events.get(p.username()).add(new Event.AnnounceReady(username));
        }

        // Check if all players are ready
        if (readyPlayers.size() == roomPlayers.size() && roomPlayers.size() >= 2) {
            // Auto-start game
            Deck deck = new Deck(roomSettings.deckCount(), roomSettings.jokerCount(), roomSettings.seed() != null ? roomSettings.seed() : 0);
            Map<String, List<Event>> startEvents = startGame(roomSettings, deck);
            // Merge start events into current events map
            for (Map.Entry<String, List<Event>> entry : startEvents.entrySet()) {
                events.putIfAbsent(entry.getKey(), new ArrayList<>());
                events.get(entry.getKey()).addAll(entry.getValue());
            }
        }

        return events;
    }

    public boolean isFull() {
        return roomPlayers.size() >= maxPlayers;
    }

    public List<User> getRoomPlayers() {
        return new ArrayList<>(roomPlayers);
    }

    public void setRoomSettings(RoomSettings settings) {
        this.roomSettings = settings;
    }

    /// Start the game with current room players and settings. Server calls this.
    /// Returns Start and StartRound events to send to clients.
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
        for (User user : users) {
            events.putIfAbsent(user.username(), new ArrayList<>());
            events.get(user.username()).add(startEvent);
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

    public List<Event> log() {
        return log;
    }


    /// Process a client-sent event. Server calls this only during game.
    /// REJECT Event.Start, Event.StartRound, Event.AnnounceRoom, Event.JoinRoom, Event.LeaveRoom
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
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Game not in progress"));
            return events;
        }
        
        // Initialize events map for all players
        for (Player player : state.players) {
            events.putIfAbsent(player.user().username(), new ArrayList<>());
        }

        if (!state.isValidEvent(abstractEvent)) {
            events.get(username).add(new Event.InvalidEventRejected("Invalid event"));
            return events;
        }

        Event modifiedEvent = state.processEvent(abstractEvent);
        log.add(modifiedEvent);
        
        // Send anonymized event to all players
        for (Player player : state.players) {
            events.get(player.user().username()).add(Event.anonymize(modifiedEvent, player.playerId()));
        }

        // Check for round end
        for (Player p : state.players) {
            if (state.playerWon(p.playerId())) {
                Event endRoundEvent = new Event.EndRound(String.format("Player %d won", p.playerId()));
                log.add(endRoundEvent);
                for (Player player : state.players) {
                    events.get(player.user().username()).add(endRoundEvent);
                }
                gameInProgress = false;
                break;
            }
        }

        if (state.deckEmpty()) {
            Event endRoundEvent = new Event.EndRound("Deck exhausted");
            log.add(endRoundEvent);
            for (Player player : state.players) {
                events.get(player.user().username()).add(endRoundEvent);
            }
            gameInProgress = false;
        }

        return events;
    }
}
