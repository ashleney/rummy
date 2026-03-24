package cz.cvut.fel.rummydev.rummy.core;

import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.player.ClosedPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.OpenPlayer;
import cz.cvut.fel.rummydev.rummy.core.player.Player;
import java.util.ArrayList;
import java.util.Arrays;
import org.jetbrains.annotations.Nullable;

public class State {
    Player[] players;
    RoomSettings settings;
    @Nullable Integer selfUserId;
    int selfPlayerId;
    
    Deck deck;
    Pile discardPile;
    int currentPlayerId;
    Meld[] melds;


    public State(@Nullable Integer selfUserId) {
        this.selfUserId = selfUserId;
    }

    public void processEvent(Event abstractEvent) {
        switch (abstractEvent) {
            case Event.Start event -> {
                players = new Player[event.users().length];
                settings = event.settings();
                discardPile = new Pile();
                melds = new Meld[0];
                for (int playerId = 0; playerId < event.users().length; playerId++) {
                    if (selfUserId == null || selfUserId.equals(event.users()[playerId].userId())) {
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
                for (int playerId = 0; playerId < players.length; playerId++) {
                    Card[] initialDraw = event.initialDraw()[playerId];
                    players[playerId].handleInitialDraw(initialDraw);
                }
            }
            case Event.Draw event -> {
                players[event.playerId()].handleDraw(event.card());
                deck.draw();
            }
            case Event.DrawFromDiscard event -> {
                Card topCard = discardPile.removeTopCard();
                players[event.playerId()].handleDraw(topCard);
            }
            case Event.Discard event -> {
                players[event.playerId()].handleDiscard(event.card());
                discardPile.addCard(event.card());
                currentPlayerId = (event.playerId() + 1) % players.length;
            }
            case Event.Meld event -> {
                players[event.playerId()].handleMeld(event.cards());
                melds = Arrays.copyOf(melds, melds.length + 1);
                melds[melds.length - 1] = Meld.createMeld(new ArrayList<>(java.util.List.of(event.cards())));
            }
            case Event.AddToMeld event -> {
                players[event.playerId()].handleAddToMeld(event.card());
                melds[event.meldId()].addCard(event.card());
            }
            case Event.EndRound _ -> {
            }
            case Event.End _ -> {
            }
        }
    }
}
