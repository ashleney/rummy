package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cz.cvut.fel.rummydev.rummy.core.meld.Meld;
import cz.cvut.fel.rummydev.rummy.core.meld.MeldCandidates;

public class Hand {
    protected final ArrayList<Card> cards;

    public Hand() {
        this.cards = new ArrayList<>();
    }

    public Hand(List<Card> cards) {
        this.cards = new ArrayList<>();
        this.cards.addAll(cards);
    }

    public void addCard(Card card) {
        cards.add(card);
    }

    public void removeCard(Card card) {
        if (!cards.remove(card)) {
            throw new IllegalArgumentException("Card is not in hand");
        }
    }

    public List<Card> cards() {
        return Collections.unmodifiableList(cards);
    }

    public List<List<Meld>> meldCombinations() {
        return meldCombinations(cards);
    }

    public List<List<Meld>> meldCombinationsWith(Card card) {
        return meldCombinationsWith(cards, card);
    }

    public static List<List<Meld>> meldCombinations(List<Card> cards) {
        return MeldCandidates.meldCombinations(cards);
    }

    public static List<List<Meld>> meldCombinationsWith(List<Card> cards, Card card) {
        return MeldCandidates.meldCombinationsWith(cards, card);
    }

    public Meld showMeld(List<Card> cardsToShow) throws IllegalArgumentException {
        List<Card> selectedCards = new ArrayList<>(cardsToShow);
        List<Card> remainingCards = new ArrayList<>(cards);
        for (Card card : selectedCards) {
            if (!remainingCards.remove(card)) {
                throw new IllegalArgumentException("Cannot show cards not present in hand");
            }
        }
        Meld meld = Meld.createMeld(new ArrayList<>(selectedCards));
        cards.clear();
        cards.addAll(remainingCards);
        return meld;
    }

    public void returnMeldToHand(List<Card> cardsToReturn) throws IllegalArgumentException {
        for (Card card : cardsToReturn) {
            if (card.isJoker()) {
                cards.add(Card.createJoker());
            } else {
                cards.add(card);
            }
        }
    }
}
