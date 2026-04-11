package cz.cvut.fel.rummydev.rummy.core.meld;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.Card.Rank;
import cz.cvut.fel.rummydev.rummy.core.Card.Suit;

public abstract class Meld {
    protected final List<Card> cards;

    protected Meld(List<Card> cards) {
        this.cards = new ArrayList<>(cards);
    }

    public enum MeldType {
        RUN,
        SET
    }

    /** Returns the concrete meld type of this meld instance. */
    public abstract MeldType getMeldType();

    protected abstract boolean validate();

    /** Creates a validated meld from cards or throws IllegalArgumentException when no meld fits. */
    public static Meld createMeld(List<Card> cards) throws IllegalArgumentException {
        if (cards.size() < 3) {
            throw new IllegalArgumentException("Cannot create a meld from less than 3 cards");
        }

        List<Integer> jokerIndices = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).isDefaultJoker()) {
                jokerIndices.add(i);
            }
        }

        if (jokerIndices.isEmpty()) {
            return tryCreateMeld(cards);
        }

        return createMeldWithJokers(cards, jokerIndices, 0);
    }

    private static Meld createMeldWithJokers(List<Card> cards, List<Integer> jokerIndices, int jokerIdx) throws IllegalArgumentException {
        if (jokerIdx >= jokerIndices.size()) {
            return tryCreateMeld(cards);
        }
        int cardIdx = jokerIndices.get(jokerIdx);

        Rank[] rankOrder = { Rank.ACE, Rank.KING, Rank.QUEEN, Rank.JACK, Rank.TEN,
                Rank.NINE, Rank.EIGHT, Rank.SEVEN, Rank.SIX, Rank.FIVE,
                Rank.FOUR, Rank.THREE, Rank.TWO };
        Suit[] suits = Suit.values();

        for (Rank rank : rankOrder) {
            for (Suit suit : suits) {
                cards.set(cardIdx, Card.createAssignedJoker(suit, rank));
                try {
                    return createMeldWithJokers(cards, jokerIndices, jokerIdx + 1);
                } catch (IllegalArgumentException e) {
                    continue;
                }   
            }
        }

        cards.set(cardIdx, Card.createJoker()); // restore original joker
        throw new IllegalArgumentException("Cards do not form a valid meld (no valid joker assignment)");
    }

    private static Meld tryCreateMeld(List<Card> cards) throws IllegalArgumentException {
        Set set = new Set(cards);
        if (set.validate()) {
            return set;
        }

        Run run = new Run(cards);
        if (run.validate()) {
            return run;
        }

        throw new IllegalArgumentException("Cards do not form a valid meld");
    }

    /** Adds a card to this meld or throws IllegalArgumentException if the meld would become invalid. */
    public void addCard(Card card) throws IllegalArgumentException {
        cards.add(card);
        if (!validate()) {
            cards.remove(cards.size() - 1);
            throw new IllegalArgumentException("Adding card would form an invalid meld");
        }
    }

    /** Returns true when this meld contains at least one joker card. */
    public boolean hasJoker() {
        for (Card card : cards) {
            if (card.isJoker()) {
                return true;
            }
        }
        return false;
    }

    /** Replaces the first joker with the given card or throws IllegalArgumentException when replacement is invalid. */
    public void replaceFirstJoker(Card replacement) {
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).isJoker()) {
                Card previous = cards.set(i, replacement);
                if (!validate()) {
                    cards.set(i, previous);
                    throw new IllegalArgumentException("Replacing joker would form an invalid meld");
                }
                return;
            }
        }
        throw new IllegalArgumentException("Meld does not contain a joker to replace");
    }

    /** Returns an immutable view of cards contained in this meld. */
    public List<Card> getCards() {
        return Collections.unmodifiableList(cards);
    }

    /** Returns the sum of card point values in this meld. */
    public int points() {
        int sum = 0;
        for (Card card : cards) {
            sum += card.getValue();
        }
        return sum;
    }

    protected void sortCards() {
        cards.sort((a, b) -> {
            int suitComparison = a.suit().compareTo(b.suit());
            if (suitComparison != 0) {
                return suitComparison;
            }
            return Integer.compare(a.getValue(), b.getValue());
        });
    }

    @Override
    /** Returns a textual representation containing meld type and cards. */
    public String toString() {
        return getMeldType() + cards.toString();
    }
}
