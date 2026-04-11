 package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;

public class Pile {
    private final ArrayList<Card> cards;

    /** Creates an empty discard pile. */
    public Pile() {
        this.cards = new ArrayList<>();
    }

    /** Adds a card on top of the pile. */
    public void addCard(Card card) {
        cards.add(card);
    }

    /** Removes and returns the top card; throws IllegalStateException if the pile is empty. */
    public Card removeTopCard() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Pile is empty");
        }
        return cards.remove(cards.size() - 1);
    }

    /** Returns the current top card without removing it; throws IllegalStateException if the pile is empty. */
    public Card topCard() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Pile is empty");
        }
        return cards.get(cards.size() - 1);
    }

    /** Returns true when the pile has no cards. */
    public boolean isEmpty() {
        return cards.isEmpty();
    }

    /** Returns the current number of cards in the pile. */
    public int size() {
        return cards.size();
    }
}
