package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.*;

public class OpenPlayer extends Player {
    protected Hand hand;

    /** Creates an open player whose cards are tracked explicitly. */
    public OpenPlayer(int playerId, User user) {
        super(playerId, user);
        this.hand = new Hand();
    }

    @Override
    /** Replaces current hand with the initial round draw. */
    public void handleInitialDraw(Card[] cards) {
        this.hand = new Hand(java.util.List.of(cards));
    }

    @Override
    /** Adds a newly drawn card to the open hand. */
    public void handleDraw(Card card) {
        this.hand.addCard(card);
    }

    @Override
    /** Removes the discarded card from the open hand. */
    public void handleDiscard(Card card) {
        this.hand.removeCard(card);
    }

    @Override
    /** Removes melded cards and marks this player as opened. */
    public void handleMeld(Card[] cards) {
        for (Card card : cards) {
            this.hand.removeCard(card);
        }
        this.hasOpenedHand = true;
    }

    @Override
    /** Removes the card contributed to an existing meld. */
    public void handleAddToMeld(Card card) {
        this.hand.removeCard(card);
    }

    @Override
    /** Returns the number of cards currently in hand. */
    public int cardCount() {
        return this.hand.getCards().size();
    }

    @Override
    /** Returns current hand cards as an array snapshot. */
    public Card[] getCards() {
        return this.hand.getCards().toArray(new Card[0]);
    }

    @Override
    /** Returns true when all requested cards are available in hand. */
    public boolean hasCards(Card[] cardsToUse) {
        java.util.ArrayList<Card> available = new java.util.ArrayList<>(hand.getCards());
        for (Card card : cardsToUse) {
            if (!available.remove(card)) {
                return false;
            }
        }
        return true;
    }

    @Override
    /** Returns whether this player has opened hand at least once this round. */
    public boolean hasOpenedHand() {
        return hasOpenedHand;
    }
}
