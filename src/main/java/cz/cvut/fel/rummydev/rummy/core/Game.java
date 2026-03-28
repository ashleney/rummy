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
    public record NetworkUpdate(Map<Integer, List<Event>> eventsByUser, boolean shouldRebroadcastRoom) {
    }

    private List<User> roomPlayers;
    private final int maxPlayers;
    private RoomSettings roomSettings;
    private boolean gameInProgress;
    private @Nullable Integer roomOwnerId;
    private java.util.Set<Integer> readyPlayers;

    protected State state;
    protected List<Event> log;

    public Game(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        this.roomPlayers = new ArrayList<>();
        this.roomSettings = null;
        this.gameInProgress = false;
        this.state = new State(null);
        this.log = new ArrayList<>();
        this.roomOwnerId = null;
        this.readyPlayers = new java.util.HashSet<>();
    }

    public synchronized NetworkUpdate processNetworkEvent(int senderUserId, Event event) {
        Map<Integer, List<Event>> events;
        boolean shouldRebroadcastRoom = false;

        if (event instanceof Event.JoinRoom joinEvent) {
            if (joinEvent.user().userId() != senderUserId) {
                events = invalidFor(senderUserId, "Join userId does not match sender");
            } else {
                events = playerJoinRoom(joinEvent.user());
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
        } else if (event instanceof Event.RemovePlayer removePlayerEvent) {
            events = playerRemovePlayer(removePlayerEvent.userId(), senderUserId);
            shouldRebroadcastRoom = hasRoomAnnouncement(events);
        } else if (event instanceof Event.EditSettings editSettingsEvent) {
            events = editSettings(senderUserId, editSettingsEvent.settings());
            shouldRebroadcastRoom = hasRoomAnnouncement(events);
        } else if (event instanceof Event.AnnounceReady readyEvent) {
            if (readyEvent.userId() != senderUserId) {
                events = invalidFor(senderUserId, "Ready userId does not match sender");
            } else {
                events = announceReady(senderUserId);
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
        } else {
            events = processClientEvent(senderUserId, event);
        }

        return new NetworkUpdate(events, shouldRebroadcastRoom);
    }

    public synchronized NetworkUpdate processClientDisconnected(int userId) {
        boolean knownPlayer = roomPlayers.stream().anyMatch(player -> player.userId() == userId);
        if (!knownPlayer) {
            return new NetworkUpdate(Collections.emptyMap(), false);
        }

        Map<Integer, List<Event>> events = playerRemovePlayer(userId, userId);
        return new NetworkUpdate(events, hasRoomAnnouncement(events));
    }

    private static Map<Integer, List<Event>> invalidFor(int userId, String reason) {
        Map<Integer, List<Event>> events = new HashMap<>();
        events.put(userId, new ArrayList<>());
        events.get(userId).add(new Event.InvalidEventRejected(reason));
        return events;
    }

    private static boolean hasRoomAnnouncement(Map<Integer, List<Event>> eventsByUser) {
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
        return new Event.AnnounceRoom(players, maxPlayers, roomSettings);
    }

    /// Handle a client joining the room. Returns events to broadcast.
    public Map<Integer, List<Event>> playerJoinRoom(User user) {
        Map<Integer, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot join mid-game
            events.put(user.userId(), new ArrayList<>());
            events.get(user.userId()).add(new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }
        
        if (isFull()) {
            events.put(user.userId(), new ArrayList<>());
            events.get(user.userId()).add(new Event.InvalidEventRejected("Room is full"));
            return events;
        }
        
        // Add player to room
        boolean alreadyJoined = roomPlayers.stream().anyMatch(p -> p.userId() == user.userId());
        if (!alreadyJoined) {
            roomPlayers.add(user);
            // First player becomes room owner
            if (roomOwnerId == null) {
                roomOwnerId = user.userId();
            }
            // Clear readiness when player joins
            readyPlayers.clear();
        }
        
        // Announce updated room to all players (including new one)
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.userId(), new ArrayList<>());
            events.get(p.userId()).add(announceEvent);
        }
        
        return events;
    }

    /// Handle a client leaving the room. Returns events to broadcast.
    public Map<Integer, List<Event>> playerRemovePlayer(int userId, int requesterId) {
        Map<Integer, List<Event>> events = new HashMap<>();
        
        if (gameInProgress) {
            // Cannot leave mid-game (could add forfeit logic here)
            events.put(userId, new ArrayList<>());
            events.get(userId).add(new Event.InvalidEventRejected("Cannot leave mid-game"));
            return events;
        }

        // Check permissions: only the player themselves or room owner can remove
        if (requesterId != userId && requesterId != roomOwnerId) {
            events.put(requesterId, new ArrayList<>());
            events.get(requesterId).add(new Event.InvalidEventRejected("Only player or room owner can remove"));
            return events;
        }
        
        roomPlayers.removeIf(p -> p.userId() == userId);
        readyPlayers.remove(userId);

        // If owner left, next player becomes owner
        if (roomOwnerId == userId && !roomPlayers.isEmpty()) {
            roomOwnerId = roomPlayers.get(0).userId();
        }
        
        // Announce updated room to all remaining players
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.userId(), new ArrayList<>());
            events.get(p.userId()).add(announceEvent);
        }
        
        return events;
    }

    /// Handle room owner editing settings. Returns events to broadcast.
    public Map<Integer, List<Event>> editSettings(int requesterId, RoomSettings newSettings) {
        Map<Integer, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            events.put(requesterId, new ArrayList<>());
            events.get(requesterId).add(new Event.InvalidEventRejected("Cannot edit settings during game"));
            return events;
        }

        // Check permissions: only room owner can edit settings
        if (requesterId != roomOwnerId) {
            events.put(requesterId, new ArrayList<>());
            events.get(requesterId).add(new Event.InvalidEventRejected("Only room owner can edit settings"));
            return events;
        }

        this.roomSettings = newSettings;
        // Clear readiness when settings change
        readyPlayers.clear();

        // Announce updated room to all players
        Event.AnnounceRoom announceEvent = getRoomState();
        for (User p : roomPlayers) {
            events.putIfAbsent(p.userId(), new ArrayList<>());
            events.get(p.userId()).add(announceEvent);
        }

        return events;
    }

    /// Handle player announcing ready. Auto-starts game if all are ready.
    public Map<Integer, List<Event>> announceReady(int userId) {
        Map<Integer, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            events.put(userId, new ArrayList<>());
            events.get(userId).add(new Event.InvalidEventRejected("Game already in progress"));
            return events;
        }

        if (roomSettings == null) {
            events.put(userId, new ArrayList<>());
            events.get(userId).add(new Event.InvalidEventRejected("Settings not configured"));
            return events;
        }

        readyPlayers.add(userId);

        // Broadcast ready status to all
        for (User p : roomPlayers) {
            events.putIfAbsent(p.userId(), new ArrayList<>());
            events.get(p.userId()).add(new Event.AnnounceReady(userId));
        }

        // Check if all players are ready
        if (readyPlayers.size() == roomPlayers.size() && roomPlayers.size() >= 2) {
            // Auto-start game
            Deck deck = new Deck(roomSettings.deckCount(), roomSettings.jokerCount(), roomSettings.seed() != null ? roomSettings.seed() : 0);
            Map<Integer, List<Event>> startEvents = startGame(roomSettings, deck);
            // Merge start events into current events map
            for (Map.Entry<Integer, List<Event>> entry : startEvents.entrySet()) {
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
    public Map<Integer, List<Event>> startGame(RoomSettings settings, Deck deck) {
        Map<Integer, List<Event>> events = new HashMap<>();
        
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
            events.putIfAbsent(user.userId(), new ArrayList<>());
            events.get(user.userId()).add(startEvent);
        }
        
        // Create initial draw for each player
        Card[][] initialDraw = dealInitialCards(deck, users.length, settings.cardsPerPlayer());
        Event.StartRound startRoundEvent = new Event.StartRound(initialDraw, 0);
        log.add(startRoundEvent);
        
        // Initialize state with StartRound event
        state.processEvent(startRoundEvent);
        
        // Send anonymized StartRound to each player
        for (Player player : state.players) {
            int userId = player.user().userId();
            events.get(userId).add(Event.anonymize(startRoundEvent, player.playerId()));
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
    public Map<Integer, List<Event>> processClientEvent(int userId, Event abstractEvent) {
        Map<Integer, List<Event>> events = new HashMap<>();
        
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
            events.put(userId, new ArrayList<>());
            events.get(userId).add(new Event.InvalidEventRejected("Clients cannot send this event type"));
            return events;
        }
        
        if (!gameInProgress || state.players == null) {
            events.put(userId, new ArrayList<>());
            events.get(userId).add(new Event.InvalidEventRejected("Game not in progress"));
            return events;
        }
        
        // Initialize events map for all players
        for (Player player : state.players) {
            events.putIfAbsent(player.user().userId(), new ArrayList<>());
        }

        if (!state.isValidEvent(abstractEvent)) {
            events.get(userId).add(new Event.InvalidEventRejected("Invalid event"));
            return events;
        }

        Event modifiedEvent = state.processEvent(abstractEvent);
        log.add(modifiedEvent);
        
        // Send anonymized event to all players
        for (Player player : state.players) {
            events.get(player.user().userId()).add(Event.anonymize(modifiedEvent, player.playerId()));
        }

        // Check for round end
        for (Player p : state.players) {
            if (state.playerWon(p.playerId())) {
                Event endRoundEvent = new Event.EndRound(String.format("Player %d won", p.playerId()));
                log.add(endRoundEvent);
                for (Player player : state.players) {
                    events.get(player.user().userId()).add(endRoundEvent);
                }
                gameInProgress = false;
                break;
            }
        }

        if (state.deckEmpty()) {
            Event endRoundEvent = new Event.EndRound("Deck exhausted");
            log.add(endRoundEvent);
            for (Player player : state.players) {
                events.get(player.user().userId()).add(endRoundEvent);
            }
            gameInProgress = false;
        }

        return events;
    }
}
