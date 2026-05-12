package cz.cvut.fel.rummydev.rummy.core;

import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.player.ClosedPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.OpenPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.Player;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.jetbrains.annotations.Nullable;

public class State {
    public enum PlayerAction {
        DRAW, DRAW_FROM_DISCARD, MELD, ADD_TO_MELD, DISCARD
    }

    Player[] players;
    RoomSettings settings;
    @Nullable
    String selfUsername;
    @Nullable
    Integer selfPlayerId;

    Deck deck;
    Pile discardPile;
    @Nullable
    Integer currentPlayerId;
    boolean currentPlayerHasDrawnThisTurn;
    boolean roundStarted;
    Meld[] melds;
    Set<String> readyPlayers;

    /** Creates mutable round state optionally bound to a local username. */
    public State(@Nullable String selfUsername) {
        this.selfUsername = selfUsername;
        this.currentPlayerHasDrawnThisTurn = false;
        this.roundStarted = false;
        this.readyPlayers = new HashSet<>();
    }

    /** Returns true when the given player currently has no cards left. */
    public boolean playerWon(int playerId) {
        return players[playerId].cardCount() == 0;
    }

    /** Returns true when the draw deck is empty. */
    public boolean deckEmpty() {
        return deck.isEmpty();
    }

    /** Returns null for valid events or a human-readable reason describing why an event is invalid. */
    public @Nullable String invalidReason(Event abstractEvent) {
        if (currentPlayerId == null) {
            return "Round not started";
        }
        return switch (abstractEvent) {
        case Event.AnnounceRoom _ -> "Server-only event type";
        case Event.JoinRoom _ -> "Server-only event type";
        case Event.AddBot _ -> "Server-only event type";
        case Event.RemovePlayer _ -> "Server-only event type";
        case Event.EditSettings _ -> "Server-only event type";
        case Event.AnnounceReady _ -> "Server-only event type";
        case Event.Start _ -> "Server-only event type";
        case Event.StartRound _ -> "Server-only event type";
        case Event.Draw event -> {
            if (event.card() != null) {
                yield "Draw request must not include a concrete card";
            }
            if (event.playerId() != currentPlayerId) {
                yield "It is not player " + event.playerId() + " turn";
            }
            if (currentPlayerHasDrawnThisTurn) {
                yield "Player has already drawn this turn";
            }
            yield null;
        }
        case Event.DrawFromDiscard event -> {
            if (event.playerId() != currentPlayerId) {
                yield "It is not player " + event.playerId() + " turn";
            }
            if (currentPlayerHasDrawnThisTurn) {
                yield "Player has already drawn this turn";
            }
            if (!settings.canDrawFromDiscardPile()) {
                yield "Drawing from discard pile is disabled by settings";
            }
            if (discardPile.isEmpty()) {
                yield "Discard pile is empty";
            }
            yield null;
        }
        case Event.Discard event -> {
            if (event.playerId() != currentPlayerId) {
                yield "It is not player " + event.playerId() + " turn";
            }
            if (!currentPlayerHasDrawnThisTurn) {
                yield "Player must draw before discarding";
            }
            if (!isValidPlayerId(event.playerId())) {
                yield "Invalid player id: " + event.playerId();
            }
            if (players[event.playerId()].cardCount() <= 0) {
                yield "Player has no cards to discard";
            }
            if (!players[event.playerId()].hasCards(new Card[] { event.card() })) {
                yield "Cannot discard a card that is not in hand";
            }
            yield null;
        }
        case Event.Meld event -> canMeldReason(event.playerId(), event.melds());
        case Event.AddToMeld event -> canAddToMeldReasonInternal(event.playerId(), event.meldId(), event.card());
        case Event.ChatMessage _ -> "Chat messages are handled by server routing";
        case Event.EndRound _ -> "Server-only event type";
        case Event.End _ -> "Server-only event type";
        case Event.InvalidEventRejected _ -> "Server-only event type";
        };
    }

    /// Is this event valid *when sent by the client*.
    /// Clients should always send valid events, this should only be checked server-side.
    /** Returns true when a client event is currently valid for this state. */
    public boolean isValidEvent(Event abstractEvent) {
        return invalidReason(abstractEvent) == null;
    }

    /** Returns currently allowed actions for the specified player id. */
    public ArrayList<PlayerAction> allowedActionsForPlayer(int playerId) {
        if (!isValidPlayerId(playerId) || currentPlayerId == null || playerId != currentPlayerId) {
            return new ArrayList<>();
        }

        ArrayList<PlayerAction> actions = new ArrayList<>();
        Player player = players[playerId];

        if (!currentPlayerHasDrawnThisTurn) {
            if (!deck.isEmpty()) {
                actions.add(PlayerAction.DRAW);
            }
            if (settings.canDrawFromDiscardPile() && !discardPile.isEmpty()) {
                actions.add(PlayerAction.DRAW_FROM_DISCARD);
            }
            return actions;
        }

        if (player.cardCount() >= 3) {
            actions.add(PlayerAction.MELD);
        }
        if (melds.length > 0 && player.cardCount() > 0) {
            actions.add(PlayerAction.ADD_TO_MELD);
        }
        if (player.cardCount() > 0) {
            actions.add(PlayerAction.DISCARD);
        }

        return actions;
    }

    /** Returns currently allowed actions for the local player. */
    public ArrayList<PlayerAction> allowedActionsForSelf() {
        if (selfPlayerId == null || !isValidPlayerId(selfPlayerId)) {
            return new ArrayList<>();
        }
        return allowedActionsForPlayer(selfPlayerId);
    }

    /** Returns currently allowed actions for the player whose turn it is. */
    public ArrayList<PlayerAction> allowedActionsForCurrentPlayer() {
        if (currentPlayerId == null || !isValidPlayerId(currentPlayerId)) {
            return new ArrayList<>();
        }
        return allowedActionsForPlayer(currentPlayerId);
    }

    /** Applies one event to state and returns the event variant that should be propagated further. */
    public Event processEvent(Event abstractEvent) {
        Event modifiedEvent = abstractEvent;
        switch (abstractEvent) {
        case Event.AnnounceRoom _ -> {}
        case Event.JoinRoom _ -> {}
        case Event.AddBot _ -> {}
        case Event.RemovePlayer _ -> {}
        case Event.EditSettings _ -> {}
        case Event.AnnounceReady event -> {
            if (event.ready()) {
                readyPlayers.add(event.username());
            } else {
                readyPlayers.remove(event.username());
            }
        }
        case Event.Start event -> {
            players = new Player[event.users().length];
            settings = event.settings();
            discardPile = new Pile();
            melds = new Meld[0];
            currentPlayerId = null;
            currentPlayerHasDrawnThisTurn = false;
            roundStarted = false;
            for (int playerId = 0; playerId < event.users().length; playerId++) {
                if (selfUsername == null || selfUsername.equals(event.users()[playerId].username())) {
                    players[playerId] = new OpenPlayer(playerId, event.users()[playerId]);
                    selfPlayerId = playerId;
                } else {
                    players[playerId] = new ClosedPlayer(playerId, event.users()[playerId]);
                }
            }
            if (settings.seed() == null) {
                deck = new Deck(settings.deckCount(), settings.jokerCount(), ThreadLocalRandom.current().nextInt());
            } else {
                deck = new Deck(settings.deckCount(), settings.jokerCount(), settings.seed());
            }
        }
        case Event.StartRound event -> {
            currentPlayerId = event.dealerId();
            currentPlayerHasDrawnThisTurn = false;
            roundStarted = true;
            if (selfUsername == null && deck != null) {
                for (Card[] initialDraw : event.initialDraw()) {
                    for (Card card : initialDraw) {
                        if (card != null) {
                            deck.removeCard(card);
                        }
                    }
                }
            }
            for (int playerId = 0; playerId < players.length; playerId++) {
                Card[] initialDraw = event.initialDraw()[playerId];
                if (players[playerId] instanceof ClosedPlayer
                        && initialDraw.length == 0
                        && settings != null) {
                    // Opponents may receive censored draws; initialize their hidden count from settings.
                    players[playerId].handleInitialDraw(new Card[settings.cardsPerPlayer()]);
                } else {
                    players[playerId].handleInitialDraw(initialDraw);
                }
            }
        }
        case Event.Draw event -> {
            Card drawnCard;
            if (event.card() == null) {
                drawnCard = deck.draw();
                modifiedEvent = new Event.Draw(event.playerId(), drawnCard);
            } else {
                deck.draw();
                drawnCard = event.card();
            }
            players[event.playerId()].handleDraw(drawnCard);
            currentPlayerHasDrawnThisTurn = true;
        }
        case Event.DrawFromDiscard event -> {
            Card topCard = discardPile.removeTopCard();
            players[event.playerId()].handleDraw(topCard);
            currentPlayerHasDrawnThisTurn = true;
        }
        case Event.Discard event -> {
            players[event.playerId()].handleDiscard(event.card());
            discardPile.addCard(event.card());
            currentPlayerId = (event.playerId() + 1) % players.length;
            currentPlayerHasDrawnThisTurn = false;
        }
        case Event.Meld event -> {
            Card[] allCards = event.flattenedCards();
            players[event.playerId()].handleMeld(allCards);

            for (Card[] meldCards : event.melds()) {
                Meld created = Meld.createMeld(new ArrayList<>(List.of(meldCards)));
                melds = Arrays.copyOf(melds, melds.length + 1);
                melds[melds.length - 1] = created;
            }
        }
        case Event.AddToMeld event -> {
            Meld targetMeld = melds[event.meldId()];
            boolean replacedJoker = false;
            if (settings.canReuseJoker() && targetMeld.hasJoker()) {
                try {
                    targetMeld.replaceFirstJoker(event.card());
                    players[event.playerId()].handleAddToMeld(event.card());
                    players[event.playerId()].handleDraw(Card.createJoker());
                    replacedJoker = true;
                } catch (IllegalArgumentException ignored) {
                    // Fall back to regular add-to-meld below.
                }
            }
            if (!replacedJoker) {
                players[event.playerId()].handleAddToMeld(event.card());
                targetMeld.addCard(event.card());
            }
        }
        case Event.ChatMessage _ -> {
            // Chat does not mutate core game state.
        }
        case Event.EndRound _ -> {
            roundStarted = false;
            currentPlayerHasDrawnThisTurn = false;
        }
        case Event.End _ -> {
            roundStarted = false;
        }
            case Event.InvalidEventRejected _ -> {}
        }

        return modifiedEvent;
    }

    /** Returns local player's id or null when unknown. */
    public @Nullable Integer selfPlayerId() {
        return selfPlayerId;
    }

    /** Returns current turn player id or null when no round is active. */
    public @Nullable Integer currentPlayerId() {
        return currentPlayerId;
    }

    /** Returns true when a round has started and not yet ended. */
    public boolean roundStarted() {
        return roundStarted;
    }

    /** Returns current players. */
    public Player[] getPlayers() {
        return players == null ? new Player[0] : players;
    }

    /** Returns current melds on table. */
    public Meld[] getMelds() {
        return melds == null ? new Meld[0] : melds;
    }

    /** Returns local player's visible cards or an empty array when unavailable. */
    public Card[] getSelfCards() {
        if (players == null || selfPlayerId == null || !isValidPlayerId(selfPlayerId)) {
            return new Card[0];
        }
        return players[selfPlayerId].getCards();
    }

    /** Returns top discard card or null when discard pile is empty. */
    public @Nullable Card topDiscardOrNull() {
        if (discardPile == null || discardPile.isEmpty()) {
            return null;
        }
        return discardPile.topCard();
    }

    /** Returns true when the given username has announced readiness. */
    public boolean isPlayerReady(String username) {
        return readyPlayers.contains(username);
    }

    /** Returns null when add-to-meld is allowed, otherwise a detailed rejection reason. */
    public @Nullable String canAddToMeldReason(int playerId, int meldId, Card card) {
        return canAddToMeldReasonInternal(playerId, meldId, card);
    }

    private boolean isValidPlayerId(int playerId) {
        return playerId >= 0 && playerId < players.length;
    }

    private @Nullable String canMeldReason(int playerId, Card[][] meldGroups) {
        if (currentPlayerId == null) {
            return "Round not started";
        }
        if (meldGroups == null || meldGroups.length == 0) {
            return "Meld must contain at least one group";
        }
        if (!isValidPlayerId(playerId)) {
            return "Invalid player id: " + playerId;
        }
        if (playerId != currentPlayerId) {
            return "It is not player " + playerId + " turn";
        }
        if (!currentPlayerHasDrawnThisTurn) {
            return "Player must draw before melding";
        }

        Card[] allCards = new Event.Meld(playerId, meldGroups).flattenedCards();
        if (allCards.length < 3) {
            return "Meld must use at least 3 cards";
        }
        if (!players[playerId].hasCards(allCards)) {
            return "Player does not own all cards used in meld";
        }
        if (settings.mustDiscardToWin() && players[playerId].cardCount() - allCards.length < 1) {
            return "Must keep at least one card to discard";
        }

        int totalPoints = 0;
        for (int i = 0; i < meldGroups.length; i++) {
            Card[] meldCards = meldGroups[i];
            if (meldCards == null || meldCards.length < 3) {
                return "Meld group " + i + " must contain at least 3 cards";
            }
            try {
                Meld created = Meld.createMeld(new ArrayList<>(List.of(meldCards)));
                totalPoints += created.points();
            } catch (IllegalArgumentException e) {
                return "Meld group " + i + " invalid: " + e.getMessage();
            }
        }

        if (!players[playerId].hasOpenedHand() && totalPoints < settings.minInitialMeldPoints()) {
            return "Initial meld points too low: " + totalPoints + " < " + settings.minInitialMeldPoints();
        }
        return null;
    }

    private @Nullable String canAddToMeldReasonInternal(int playerId, int meldId, Card card) {
        if (currentPlayerId == null) {
            return "Round not started";
        }
        if (!isValidPlayerId(playerId)) {
            return "Invalid player id: " + playerId;
        }
        if (playerId != currentPlayerId) {
            return "It is not player " + playerId + " turn";
        }
        if (!currentPlayerHasDrawnThisTurn) {
            return "Player must draw before adding to meld";
        }
        if (!players[playerId].hasCards(new Card[] { card })) {
            return "Player does not own card used for add-to-meld";
        }
        if (meldId < 0 || meldId >= melds.length || melds[meldId] == null) {
            return "Invalid meld id: " + meldId;
        }

        ArrayList<Card> replacementCandidate = new ArrayList<>(melds[meldId].getCards());
        int firstJokerIndex = -1;
        for (int i = 0; i < replacementCandidate.size(); i++) {
            if (replacementCandidate.get(i).isJoker()) {
                firstJokerIndex = i;
                break;
            }
        }
        if (settings.canReuseJoker() && firstJokerIndex >= 0) {
            replacementCandidate.set(firstJokerIndex, card);
            try {
                Meld.createMeld(replacementCandidate);
                return null;
            } catch (IllegalArgumentException ignored) {
                // Try normal add validation below.
            }
        }

        if (settings.mustDiscardToWin() && players[playerId].cardCount() <= 1) {
            return "Must keep at least one card to discard";
        }

        ArrayList<Card> candidateCards = new ArrayList<>(melds[meldId].getCards());
        candidateCards.add(card);
        try {
            Meld.createMeld(candidateCards);
            return null;
        } catch (IllegalArgumentException e) {
            return "Cannot add card to meld: " + e.getMessage();
        }
    }

}
