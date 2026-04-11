package cz.cvut.fel.rummydev.rummy.core.meld;

import java.util.List;

import cz.cvut.fel.rummydev.rummy.core.Card;

public class Run extends Meld {
    private boolean aceHigh;
    
    protected Run(List<Card> cards) {
        super(cards);
        this.aceHigh = false;
    }

    @Override
    /** Returns RUN as the meld type. */
    public MeldType getMeldType() {
        return MeldType.RUN;
    }

    @Override
    protected boolean validate() {
        if (cards.size() < 3) {
            return false;
        }

        Card.Suit runSuit = cards.get(0).suit();
        for (Card card : cards) {
            if (card.suit() != runSuit) {
                return false;
            }
        }

        aceHigh = true;
        sortCards();
        if (hasConsecutiveRanks()) {
            return true;
        }

        aceHigh = false;
        sortCards();
        if (hasConsecutiveRanks()) {
            return true;
        }

        return false;
    }

    @Override
    protected void sortCards() {
        cards.sort((a, b) -> {
            int suitComparison = a.suit().compareTo(b.suit());
            if (suitComparison != 0) {
                return suitComparison;
            }
            return Integer.compare(getOrderedValue(a), getOrderedValue(b));
        });
    }

    private boolean hasConsecutiveRanks() {
        for (int i = 0; i < cards.size() - 1; i++) {
            Card current = cards.get(i);
            Card next = cards.get(i + 1);

            if (current.rank() == next.rank()) {
                return false;
            }

            if (getOrderedValue(next) - getOrderedValue(current) != 1) {
                return false;
            }
        }

        return true;
    }

    private int getOrderedValue(Card card) {
        if (aceHigh && card.rank() == Card.Rank.ACE) {
            return Card.Rank.KING.value + 1;
        }
        return card.getValue();
    }

    @Override
    /** Returns a human-readable representation of this run. */
    public String toString() {
        return "Run" + cards;
    }
}
