package cz.cvut.fel.rummydev.rummy.core.player;

import cz.cvut.fel.rummydev.rummy.core.*;

public class OpenPlayer extends Player {
    protected Hand hand;

    public OpenPlayer(int playerId, User user) {
        super(playerId, user);
        this.hand = new Hand();
    }

    @Override
    public void handleInitialDraw(Card[] cards) {
        this.hand = new Hand(java.util.List.of(cards));
    }

    @Override
    public void handleDraw(Card card) {
        this.hand.addCard(card);
    }

    @Override
    public void handleDiscard(Card card) {
        this.hand.removeCard(card);
    }

    @Override
    public void handleMeld(Card[] cards) {
        for (Card card : cards) {
            this.hand.removeCard(card);
        }
        this.hasOpenedHand = true;
    }

    @Override
    public void handleAddToMeld(Card card) {
        this.hand.removeCard(card);
    }

    @Override
    public int cardCount() {
        return this.hand.cards().size();
    }

    @Override
    public Card[] cards() {
        return this.hand.cards().toArray(new Card[0]);
    }

    @Override
    public boolean hasCards(Card[] cardsToUse) {
        java.util.ArrayList<Card> available = new java.util.ArrayList<>(hand.cards());
        for (Card card : cardsToUse) {
            if (!available.remove(card)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean hasOpenedHand() {
        return hasOpenedHand;
    }
}
