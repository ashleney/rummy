package cz.cvut.fel.rummydev.rummy.core.meld;

import java.util.HashSet;
import java.util.List;

import cz.cvut.fel.rummydev.rummy.core.Card;

public class Set extends Meld {

    protected Set(List<Card> cards) {
        super(cards);
    }

    @Override
    public MeldType getMeldType() {
        return MeldType.SET;
    }

    @Override
    protected boolean validate() {
        if (cards.size() < 3) {
            return false;
        }

        sortCards();

        Card.Rank rank = cards.get(0).rank();
        java.util.Set<Card.Suit> suits = new HashSet<>();
        for (Card card : cards) {
            if (card.rank() != rank || !suits.add(card.suit())) {
                return false;
            }
        }

        return true;
    }

    @Override
    public String toString() {
        return "Set" + cards;
    }
}
