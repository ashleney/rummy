package cz.cvut.fel.rummydev.rummy.core;

import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.player.ClosedPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.OpenPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.Player;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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

    public State(@Nullable String selfUsername) {
        this.selfUsername = selfUsername;
        this.currentPlayerHasDrawnThisTurn = false;
        this.roundStarted = false;
    }

    public boolean playerWon(int playerId) {
        return players[playerId].cardCount() == 0;
    }

    public boolean deckEmpty() {
        return deck.isEmpty();
    }

    /// Is this event valid *when sent by the client*.
    /// Clients should always send valid events, this should only be checked server-side.
    public boolean isValidEvent(Event abstractEvent) {
        if (currentPlayerId == null) {
            return false;
        }
        return switch (abstractEvent) {
        case Event.AnnounceRoom _ -> false;
        case Event.JoinRoom _ -> false;
        case Event.RemovePlayer _ -> false;
        case Event.EditSettings _ -> false;
        case Event.AnnounceReady _ -> false;
        case Event.Start _ -> false;
        case Event.StartRound _ -> false;
        case Event.Draw event -> event.card() == null && event.playerId() == currentPlayerId && !currentPlayerHasDrawnThisTurn;
        case Event.DrawFromDiscard event -> event.playerId() == currentPlayerId && !currentPlayerHasDrawnThisTurn && settings.canDrawFromDiscardPile()
                && !discardPile.isEmpty();
        case Event.Discard event -> event.playerId() == currentPlayerId && currentPlayerHasDrawnThisTurn && players[event.playerId()].cardCount() > 0 && players[event.playerId()].hasCards(new Card[] { event.card() });
        case Event.Meld event -> canMeld(event.playerId(), event.melds());
        case Event.AddToMeld event -> canAddToMeld(event.playerId(), event.meldId(), event.card());
        case Event.EndRound _ -> false;
        case Event.End _ -> false;
        case Event.InvalidEventRejected _ -> false;
        };
    }

    public List<PlayerAction> allowedActionsForPlayer(int playerId) {
        if (!isValidPlayerId(playerId) || currentPlayerId == null || playerId != currentPlayerId) {
            return List.of();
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
            return List.copyOf(actions);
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

        return List.copyOf(actions);
    }

    public List<PlayerAction> allowedActionsForSelf() {
        if (selfPlayerId == null || !isValidPlayerId(selfPlayerId)) {
            return List.of();
        }
        return allowedActionsForPlayer(selfPlayerId);
    }

    public List<PlayerAction> allowedActionsForCurrentPlayer() {
        if (currentPlayerId == null || !isValidPlayerId(currentPlayerId)) {
            return List.of();
        }
        return allowedActionsForPlayer(currentPlayerId);
    }

    public Event processEvent(Event abstractEvent) {
        Event modifiedEvent = abstractEvent;
        switch (abstractEvent) {
        case Event.AnnounceRoom _ -> {}
        case Event.JoinRoom _ -> {}
        case Event.RemovePlayer _ -> {}
        case Event.EditSettings _ -> {}
        case Event.AnnounceReady _ -> {}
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
                deck = Deck.createHiddenDeck(settings.deckCount(), settings.jokerCount());
            } else {
                deck = new Deck(settings.deckCount(), settings.jokerCount(), settings.seed());
            }
        }
        case Event.StartRound event -> {
            currentPlayerId = event.dealerId();
            currentPlayerHasDrawnThisTurn = false;
            roundStarted = true;
            for (int playerId = 0; playerId < players.length; playerId++) {
                Card[] initialDraw = event.initialDraw()[playerId];
                players[playerId].handleInitialDraw(initialDraw);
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
            players[event.playerId()].handleAddToMeld(event.card());
            melds[event.meldId()].addCard(event.card());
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

    private boolean isValidPlayerId(int playerId) {
        return playerId >= 0 && playerId < players.length;
    }

    private boolean canMeld(int playerId, Card[][] meldGroups) {
        if (meldGroups.length == 0 || currentPlayerId == null || playerId != currentPlayerId || !currentPlayerHasDrawnThisTurn) {
            return false;
        }

        Card[] allCards = new Event.Meld(playerId, meldGroups).flattenedCards();
        if (allCards.length < 3 || !players[playerId].hasCards(allCards)) {
            return false;
        }
        if (settings.mustDiscardToWin() && players[playerId].cardCount() - allCards.length < 1) {
            return false;
        }

        int totalPoints = 0;
        try {
            for (Card[] meldCards : meldGroups) {
                if (meldCards == null || meldCards.length < 3) {
                    return false;
                }
                Meld created = Meld.createMeld(new ArrayList<>(List.of(meldCards)));
                totalPoints += created.points();
            }
        } catch (IllegalArgumentException e) {
            return false;
        }

        if (!players[playerId].hasOpenedHand() && totalPoints < settings.minInitialMeldPoints()) {
            return false;
        }
        return true;
    }

    private boolean canAddToMeld(int playerId, int meldId, Card card) {
        if (currentPlayerId == null || playerId != currentPlayerId || !currentPlayerHasDrawnThisTurn) {
            return false;
        }
        if (!players[playerId].hasCards(new Card[] { card })) {
            return false;
        }
        if (meldId < 0 || meldId >= melds.length || melds[meldId] == null) {
            return false;
        }
        if (settings.mustDiscardToWin() && players[playerId].cardCount() <= 1) {
            return false;
        }

        ArrayList<Card> candidateCards = new ArrayList<>(melds[meldId].getCards());
        candidateCards.add(card);
        try {
            Meld.createMeld(candidateCards);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

}
