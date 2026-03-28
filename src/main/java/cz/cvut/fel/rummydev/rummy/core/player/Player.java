package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.User;

public abstract class Player {
    protected final int playerId;
    protected final User user;
    protected boolean hasOpenedHand;

    public Player(int playerId, User user) {
        this.playerId = playerId;
        this.user = user;
        this.hasOpenedHand = false;
    }

    public User user() {
        return this.user;
    }
    public int playerId() {
        return this.playerId;
    }

    public abstract void handleInitialDraw(Card[] cards);
    public abstract void handleDraw(Card card);
    public abstract void handleDiscard(Card card);
    public abstract void handleMeld(Card[] cards);
    public abstract void handleAddToMeld(Card card);
    public abstract int cardCount();
    public abstract Card[] cards();
    public abstract boolean hasCards(Card[] cardsToUse);
    public abstract boolean hasOpenedHand();
}
