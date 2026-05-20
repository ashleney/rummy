package cz.cvut.fel.rummydev.rummy.core;


import cz.cvut.fel.rummydev.rummy.core.player.Player;
import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.meld.MeldCandidates;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import org.jetbrains.annotations.Nullable;

/// Server-side game controller. Manages pre-game lobby and in-game state.
public class Game {
    /** Result of processing one network action with routed events and rebroadcast hint. */
    public record NetworkUpdate(Map<String, List<Event>> eventsByUser, boolean shouldRebroadcastRoom) {
    }

    private final ArrayList<User> roomPlayers;
    private final int maxPlayers;
    private RoomSettings roomSettings;
    private boolean gameInProgress;
    private int completedRounds;
    private @Nullable String roomOwnerUsername;
    private final java.util.Set<String> readyPlayers;
    private final java.util.Set<String> botPlayers;
    private Map<String, ArrayList<Card>> botHands;

    protected final State state;
    protected final ArrayList<Event> log;

    /** Creates a server-side game controller for a room with the given max player count. */
    public Game(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        this.roomPlayers = new ArrayList<>();
        this.roomSettings = null;
        this.gameInProgress = false;
        this.completedRounds = 0;
        this.state = new State(null);
        this.log = new ArrayList<>();
        this.roomOwnerUsername = null;
        this.readyPlayers = new java.util.HashSet<>();
        this.botPlayers = new java.util.HashSet<>();
        this.botHands = new HashMap<>();
    }

    /** Processes one network event and returns routed user events plus room rebroadcast hint. */
    public synchronized NetworkUpdate processNetworkEvent(String senderUsername, Event event) {
        Map<String, List<Event>> events;
        boolean shouldRebroadcastRoom = false;

        switch (event) {
            case Event.JoinRoom(User user) -> {
                if (!user.username().equals(senderUsername)) {
                    events = invalidFor(senderUsername, "Join username does not match sender");
                } else {
                    events = playerJoinRoom(user);
                    shouldRebroadcastRoom = hasRoomAnnouncement(events);
                }
            }
            case Event.RemovePlayer(String username) -> {
                events = playerRemovePlayer(username, senderUsername);
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
            case Event.EditSettings(RoomSettings settings) -> {
                events = editSettings(senderUsername, settings);
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
            case Event.AddBot addBot -> {
                events = addBot(senderUsername);
                shouldRebroadcastRoom = hasRoomAnnouncement(events);
            }
            case Event.AnnounceReady readyEvent -> {
                if (!readyEvent.username().equals(senderUsername)) {
                    events = invalidFor(senderUsername, "Ready username does not match sender");
                } else {
                    events = announceReady(senderUsername);
                    shouldRebroadcastRoom = hasRoomAnnouncement(events);
                }
            }
            case Event.ChatMessage chatMessage -> events = processChatMessage(senderUsername, chatMessage);
            case null, default -> events = processClientEvent(senderUsername, event);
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
            resetReadinessAfterRosterChange();
        }
        
        // Announce updated room to all players (including new one)
        addForAllRoomPlayers(events, currentRoomAnnouncement());
        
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
        botPlayers.remove(username);
        botHands.remove(username);
        readyPlayers.remove(username);
        resetReadinessAfterRosterChange();

        // If owner left, next player becomes owner
        if (username.equals(roomOwnerUsername) && !roomPlayers.isEmpty()) {
            roomOwnerUsername = roomPlayers.getFirst().username();
        }
        
        // Announce updated room to all remaining players
        addForAllRoomPlayers(events, currentRoomAnnouncement());
        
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
        resetReadinessAfterRosterChange();

        // Announce updated room to all players
        addForAllRoomPlayers(events, currentRoomAnnouncement());

        return events;
    }

    /** Handles host request to add a bot and returns updated room events. */
    public Map<String, List<Event>> addBot(String requesterUsername) {
        Map<String, List<Event>> events = new HashMap<>();

        if (gameInProgress) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Cannot add bots during game"));
            return events;
        }

        if (!requesterUsername.equals(roomOwnerUsername)) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Only room owner can add bots"));
            return events;
        }

        if (isFull()) {
            addForUser(events, requesterUsername, new Event.InvalidEventRejected("Room is full"));
            return events;
        }

        String botUsername = generateBotUsername();
        botPlayers.add(botUsername);
        roomPlayers.add(new User(botUsername, "BOT"));
        resetReadinessAfterRosterChange();

        addForAllRoomPlayers(events, currentRoomAnnouncement());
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

    /** Returns usernames that are currently ready in the lobby. */
    public java.util.Set<String> getReadyPlayers() {
        return new HashSet<>(readyPlayers);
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
        this.completedRounds = 0;
        this.botHands = new HashMap<>();
        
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
        
        startRound(deck, events, 0);
        
        return events;
    }

    private void startRound(Deck deck, Map<String, List<Event>> events, int dealerId) {
        if (state.players == null) {
            return;
        }

        state.deck = deck;
        state.discardPile = new Pile();
        state.melds = new Meld[0];

        Card[][] initialDraw = dealInitialCards(deck, state.players.length, roomSettings.cardsPerPlayer());
        Event.StartRound startRoundEvent = new Event.StartRound(initialDraw, dealerId);
        log.add(startRoundEvent);

        botHands = new HashMap<>();
        for (int playerId = 0; playerId < state.players.length; playerId++) {
            String username = state.players[playerId].user().username();
            if (botPlayers.contains(username)) {
                botHands.put(username, new ArrayList<>(Arrays.asList(initialDraw[playerId])));
            }
        }

        state.processEvent(startRoundEvent);

        for (Player player : state.players) {
            String username = player.user().username();
            events.computeIfAbsent(username, ignored -> new ArrayList<>());
            events.get(username).add(Event.anonymize(startRoundEvent, player.playerId()));
            events.get(username).add(new Event.ChatMessage("SYSTEM", "Round started.", true));
        }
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
        if (processSingleEvent(username, abstractEvent, events) == null) {
            return events;
        }

        continueBotTurns(events);
        return events;
    }

    private @Nullable Event processSingleEvent(String username, Event abstractEvent, Map<String, List<Event>> events) {
        // Reject server-generated events
        if (abstractEvent instanceof Event.Start
                || abstractEvent instanceof Event.StartRound
                || abstractEvent instanceof Event.AnnounceRoom
                || abstractEvent instanceof Event.JoinRoom
                || abstractEvent instanceof Event.AddBot
                || abstractEvent instanceof Event.RemovePlayer
                || abstractEvent instanceof Event.EditSettings
                || abstractEvent instanceof Event.AnnounceReady
                || abstractEvent instanceof Event.EndRound
                || abstractEvent instanceof Event.End) {
            events.put(username, new ArrayList<>());
            events.get(username).add(new Event.InvalidEventRejected("Clients cannot send this event type"));
            return null;
        }

        if (!gameInProgress || state.players == null) {
            addForUser(events, username, new Event.InvalidEventRejected("Game not in progress"));
            return null;
        }

        // Initialize events map for all players
        for (Player player : state.players) {
            events.computeIfAbsent(player.user().username(), ignored -> new ArrayList<>());
        }

        String invalidReason = state.invalidReason(abstractEvent);
        if (invalidReason != null) {
            events.get(username).add(new Event.InvalidEventRejected(invalidReason));
            events.get(username).add(new Event.ChatMessage("SYSTEM", invalidReason, true));
            return null;
        }

        Card discardTopBeforeDrawFromDiscard = abstractEvent instanceof Event.DrawFromDiscard ? state.topDiscardOrNull() : null;
        Event modifiedEvent;
        try {
            modifiedEvent = state.processEvent(abstractEvent);
        } catch (RuntimeException e) {
            String reason = e.getMessage() == null
                    ? "Event processing failed: " + e.getClass().getSimpleName()
                    : e.getMessage();
            events.get(username).add(new Event.InvalidEventRejected(reason));
            events.get(username).add(new Event.ChatMessage("SYSTEM", reason, true));
            return null;
        }
        log.add(modifiedEvent);
        updateBotHand(username, abstractEvent, modifiedEvent, discardTopBeforeDrawFromDiscard);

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
                if (!startNextRound(events)) {
                    gameInProgress = false;
                    Event.End endEvent = new Event.End();
                    log.add(endEvent);
                    for (Player player : state.players) {
                        events.get(player.user().username()).add(endEvent);
                        events.get(player.user().username()).add(new Event.ChatMessage("SYSTEM", "Game ended.", true));
                    }
                }
                return modifiedEvent;
            }
        }

        if (state.deckEmpty()) {
            Event.EndRound endRoundEvent = new Event.EndRound("Deck exhausted");
            log.add(endRoundEvent);
            for (Player player : state.players) {
                events.get(player.user().username()).add(endRoundEvent);
                events.get(player.user().username()).add(new Event.ChatMessage("SYSTEM", "Round ended: " + endRoundEvent.reason(), true));
            }
            if (!startNextRound(events)) {
                gameInProgress = false;
                Event.End endEvent = new Event.End();
                log.add(endEvent);
                for (Player player : state.players) {
                    events.get(player.user().username()).add(endEvent);
                    events.get(player.user().username()).add(new Event.ChatMessage("SYSTEM", "Game ended.", true));
                }
            }
        }

        return modifiedEvent;
    }

    private boolean startNextRound(Map<String, List<Event>> events) {
        if (roomSettings == null || state.players == null) {
            return false;
        }
        if (completedRounds + 1 >= roomSettings.roundCount()) {
            return false;
        }

        completedRounds++;
        int effectiveSeed = roomSettings.seed() != null
                ? roomSettings.seed() + completedRounds
                : ThreadLocalRandom.current().nextInt();
        Deck deck = new Deck(roomSettings.deckCount(), roomSettings.jokerCount(), effectiveSeed);
        startRound(deck, events, completedRounds % state.players.length);
        return true;
    }

    private void continueBotTurns(Map<String, List<Event>> events) {
        int safetyCounter = 0;
        while (gameInProgress && currentBotUsername() != null && safetyCounter++ < 20) {
            String botUsername = currentBotUsername();
            Integer botPlayerId = findPlayerId(botUsername);
            if (botPlayerId == null) {
                return;
            }

            if (!state.currentPlayerHasDrawnThisTurn) {
                // PERFORMANCE: Skip expensive discard preference calculation, always draw from deck
                // Card topDiscard = state.topDiscardOrNull();
                // boolean shouldDrawDiscard = topDiscard != null && shouldPreferDiscard(botUsername, topDiscard);
                // Event drawEvent = shouldDrawDiscard
                //         ? new Event.DrawFromDiscard(botPlayerId)
                //         : new Event.Draw(botPlayerId, null);
                Event drawEvent = new Event.Draw(botPlayerId, null);
                if (processSingleEvent(botUsername, drawEvent, events) == null || !gameInProgress) {
                    return;
                }
            }

            if (!gameInProgress || state.currentPlayerId == null || !Objects.requireNonNull(botUsername).equals(state.players[state.currentPlayerId].user().username())) {
                continue;
            }

            // PERFORMANCE: Skip expensive meld combination analysis
            // ArrayList<Card> botHand = botHands.get(botUsername);
            // if (botHand != null && !botHand.isEmpty()) {
            //     List<List<Meld>> combinations = MeldCandidates.meldCombinations(new ArrayList<>(botHand));
            //     List<Meld> bestCombo = chooseBestMeldCombination(botUsername, combinations);
            //     if (!bestCombo.isEmpty()) {
            //         Card[][] meldGroups = new Card[bestCombo.size()][];
            //         for (int i = 0; i < bestCombo.size(); i++) {
            //             meldGroups[i] = bestCombo.get(i).getCards().toArray(new Card[0]);
            //         }
            //         if (processSingleEvent(botUsername, new Event.Meld(botPlayerId, meldGroups), events) == null || !gameInProgress) {
            //             return;
            //         }
            //     }
            // }

            if (!gameInProgress || state.currentPlayerId == null || !botUsername.equals(state.players[state.currentPlayerId].user().username())) {
                continue;
            }

            ArrayList<Card> currentHand = botHands.get(botUsername);
            if (currentHand == null || currentHand.isEmpty()) {
                return;
            }

            Card discard = chooseDiscardCard(currentHand);
            if (processSingleEvent(botUsername, new Event.Discard(botPlayerId, discard), events) == null) {
                return;
            }
        }
    }

    private void updateBotHand(String username, Event abstractEvent, Event modifiedEvent, Card discardedFromDiscardPile) {
        ArrayList<Card> botHand = botHands.get(username);
        if (botHand == null) {
            return;
        }

        switch (abstractEvent) {
        case Event.Draw event -> {
            if (modifiedEvent instanceof Event.Draw modifiedDraw && modifiedDraw.card() != null) {
                botHand.add(modifiedDraw.card());
            }
        }
        case Event.DrawFromDiscard _ -> {
            if (discardedFromDiscardPile != null) {
                botHand.remove(discardedFromDiscardPile);
            }
        }
        case Event.Discard event -> botHand.remove(event.card());
        case Event.Meld event -> {
            for (Card card : event.flattenedCards()) {
                botHand.remove(card);
            }
        }
        case Event.AddToMeld event -> botHand.remove(event.card());
        default -> {
        }
        }
    }

    private boolean shouldPreferDiscard(String botUsername, Card topDiscard) {
        ArrayList<Card> hand = botHands.get(botUsername);
        if (hand == null || hand.isEmpty()) {
            return false;
        }

        int scoreWithoutDiscard = bestMeldScore(hand);
        ArrayList<Card> withDiscard = new ArrayList<>(hand);
        withDiscard.add(topDiscard);
        int scoreWithDiscard = bestMeldScore(withDiscard);
        return scoreWithDiscard > scoreWithoutDiscard;
    }

    private List<Meld> chooseBestMeldCombination(String botUsername, List<List<Meld>> combinations) {
        Integer playerId = findPlayerId(botUsername);
        boolean alreadyOpened = playerId != null && state.players != null && state.players[playerId].hasOpenedHand();

        List<Meld> best = List.of();
        int bestScore = 0;
        int bestCardCount = 0;
        for (List<Meld> combination : combinations) {
            int score = 0;
            int cardCount = 0;
            for (Meld meld : combination) {
                score += meld.points();
                cardCount += meld.getCards().size();
            }
            if (!alreadyOpened && state.settings != null && score < state.settings.minInitialMeldPoints()) {
                continue;
            }
            if (score > bestScore || (score == bestScore && cardCount > bestCardCount)) {
                bestScore = score;
                bestCardCount = cardCount;
                best = combination;
            }
        }
        return best;
    }

    private int bestMeldScore(List<Card> cards) {
        int bestScore = 0;
        for (List<Meld> combination : MeldCandidates.meldCombinations(new ArrayList<>(cards))) {
            int score = 0;
            for (Meld meld : combination) {
                score += meld.points();
            }
            if (score > bestScore) {
                bestScore = score;
            }
        }
        return bestScore;
    }

    private Card chooseDiscardCard(List<Card> cards) {
        Card bestCard = cards.getFirst();
        for (Card card : cards) {
            if (card.getValue() < bestCard.getValue()) {
                bestCard = card;
            }
        }
        return bestCard;
    }

    private @Nullable Integer findPlayerId(String username) {
        if (state.players == null) {
            return null;
        }
        for (Player player : state.players) {
            if (player.user().username().equals(username)) {
                return player.playerId();
            }
        }
        return null;
    }

    private @Nullable String currentBotUsername() {
        if (state.players == null || state.currentPlayerId == null || state.currentPlayerId < 0 || state.currentPlayerId >= state.players.length) {
            return null;
        }
        String username = state.players[state.currentPlayerId].user().username();
        return botPlayers.contains(username) ? username : null;
    }

    private void resetReadinessAfterRosterChange() {
        readyPlayers.clear();
        readyPlayers.addAll(botPlayers);
    }

    private Event.AnnounceRoom currentRoomAnnouncement() {
        return new Event.AnnounceRoom(roomPlayers.toArray(new User[0]), maxPlayers, null, roomSettings, new HashSet<>(readyPlayers));
    }

    private String generateBotUsername() {
        String[] adjectives = {
                "Swift", "Brave", "Clever", "Witty", "Nimble", "Bold", "Calm", "Lucky",
                "Merry", "Shiny", "Quiet", "Gentle", "Bright", "Cool", "Rapid", "Tidy"
        };
        String[] nouns = {
                "Fox", "Otter", "Eagle", "Panda", "Wolf", "Hawk", "Lynx", "Raven",
                "Turtle", "Falcon", "Badger", "Tiger", "Swan", "Viper", "Orca", "Koala"
        };
        while (true) {
            String adjective = adjectives[ThreadLocalRandom.current().nextInt(adjectives.length)];
            String noun = nouns[ThreadLocalRandom.current().nextInt(nouns.length)];
            int number = ThreadLocalRandom.current().nextInt(1, 100);
            String generatedName = "Bot" + adjective + noun + number;
            boolean alreadyUsed = false;
            for (User player : roomPlayers) {
                if (player.username().equals(generatedName)) {
                    alreadyUsed = true;
                    break;
                }
            }
            if (!alreadyUsed) {
                return generatedName;
            }
        }
    }
}
