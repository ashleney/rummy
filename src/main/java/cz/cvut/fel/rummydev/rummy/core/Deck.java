package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

public class Deck {
    ArrayList<Card> cards;

    /** Creates and shuffles a deck set with the given deck/joker counts and seed. */
    public Deck(int deckCount, int jokerCount, int seed) {
        this.cards = new ArrayList<Card>(deckCount * 52 + jokerCount);
        for (int i = 0; i < deckCount; i++) {
            for (Card.Suit suit : Card.Suit.values()) {
                for (Card.Rank rank : Card.Rank.values()) {
                    cards.add(new Card(suit, rank));
                }
            }
        }
        for (int i = 0; i < jokerCount; i++) {
            cards.add(Card.createJoker());
        }

        Collections.shuffle(cards, new Random(seed));
    }

    /** Creates a hidden deck containing only unknown cards for client-side visibility limits. */
    public static Deck createHiddenDeck(int deckCount, int jokerCount) {
        Deck deck = new Deck(0, 0, 0);
        deck.cards = new ArrayList<Card>(deckCount * 52 + jokerCount);
        for (int i = 0; i < deckCount; i++) {
            for (int j = 0; j < 52; j++) {
                deck.cards.add(Card.createUnknown());
            }
        }
        for (int i = 0; i < jokerCount; i++) {
            deck.cards.add(Card.createUnknown());
        }
        return deck;
    }

    /** Returns true when no cards remain in the deck. */
    public boolean isEmpty() {
        return cards.isEmpty();
    }

    /** Returns the number of cards currently in the deck. */
    public int size() {
        return cards.size();
    }

    /** Draws and removes the top card; throws IllegalStateException if the deck is empty. */
    public Card draw() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Deck is empty");
        }
        return cards.remove(cards.size() - 1);
    }

    /** Removes the first matching card from the deck and returns whether removal succeeded. */
    public boolean removeCard(Card card) {
        return cards.remove(card);
    }
}
