package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.User;

public abstract class Player {
    protected final int playerId;
    protected final User user;
    protected boolean hasOpenedHand;

    /** Creates a player wrapper for the given logical player id and user identity. */
    public Player(int playerId, User user) {
        this.playerId = playerId;
        this.user = user;
        this.hasOpenedHand = false;
    }

    /** Returns user identity metadata for this player. */
    public User user() {
        return this.user;
    }
    /** Returns this player's numeric id. */
    public int playerId() {
        return this.playerId;
    }

    /** Applies initial dealt cards at round start. */
    public abstract void handleInitialDraw(Card[] cards);
    /** Applies a single drawn card to this player's state. */
    public abstract void handleDraw(Card card);
    /** Applies a discard action to this player's state. */
    public abstract void handleDiscard(Card card);
    /** Applies a meld action removing shown cards from this player's state. */
    public abstract void handleMeld(Card[] cards);
    /** Applies adding one card from this player to a table meld. */
    public abstract void handleAddToMeld(Card card);
    /** Returns the current number of cards this player holds. */
    public abstract int cardCount();
    /** Returns a snapshot of cards visible for this player representation. */
    public abstract Card[] cards();
    /** Returns true when this player can provide all requested cards. */
    public abstract boolean hasCards(Card[] cardsToUse);
    /** Returns true when this player has already opened a hand this round. */
    public abstract boolean hasOpenedHand();
}
