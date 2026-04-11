package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

public class Deck {
    ArrayList<Card> cards;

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

    public boolean isEmpty() {
        return cards.isEmpty();
    }

    public int size() {
        return cards.size();
    }

    public Card draw() {
        if (cards.isEmpty()) {
            throw new IllegalStateException("Deck is empty");
        }
        return cards.remove(cards.size() - 1);
    }

    public boolean removeCard(Card card) {
        return cards.remove(card);
    }
}
