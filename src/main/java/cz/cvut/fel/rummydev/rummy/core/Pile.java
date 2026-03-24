 package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;

public class Pile {
    private final ArrayList<Card> cards;

    public Pile() {
        this.cards = new ArrayList<>();
    }

    public void addCard(Card card) {
        cards.add(card);
    }

    public Card removeTopCard() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Pile is empty");
        }
        return cards.remove(cards.size() - 1);
    }

    public Card topCard() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Pile is empty");
        }
        return cards.get(cards.size() - 1);
    }

    public boolean isEmpty() {
        return cards.isEmpty();
    }

    public int size() {
        return cards.size();
    }
}
