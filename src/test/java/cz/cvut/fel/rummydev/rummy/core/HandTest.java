package cz.cvut.fel.rummydev.rummy.core;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import cz.cvut.fel.rummydev.rummy.core.Card.Rank;
import cz.cvut.fel.rummydev.rummy.core.Card.Suit;
import cz.cvut.fel.rummydev.rummy.core.meld.Meld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class HandTest {

    private static List<Card> cards(Card... cards) {
        return new ArrayList<>(List.of(cards));
    }

    @Test
    void addCardAppendsToHand() {
        Hand hand = new Hand(cards(new Card(Suit.HEARTS, Rank.TWO)));

        hand.addCard(new Card(Suit.SPADES, Rank.KING));

        assertEquals(2, hand.getCards().size());
        assertTrue(hand.getCards().contains(new Card(Suit.SPADES, Rank.KING)));
    }

    @Test
    void handCardsAreSortedByRankThenSuit() {
        Hand hand = new Hand(cards(
                new Card(Suit.SPADES, Rank.KING),
                new Card(Suit.HEARTS, Rank.TWO),
                new Card(Suit.CLUBS, Rank.TWO),
                new Card(Suit.DIAMONDS, Rank.TWO),
                new Card(Suit.HEARTS, Rank.ACE)));

        assertEquals(List.of(
                new Card(Suit.HEARTS, Rank.ACE),
                new Card(Suit.HEARTS, Rank.TWO),
                new Card(Suit.DIAMONDS, Rank.TWO),
                new Card(Suit.CLUBS, Rank.TWO),
                new Card(Suit.SPADES, Rank.KING)), hand.getCards());
    }

    @Test
    void removeCardRemovesExistingCard() {
        Hand hand = new Hand(cards(
                new Card(Suit.HEARTS, Rank.TWO),
                new Card(Suit.CLUBS, Rank.THREE)));

        hand.removeCard(new Card(Suit.HEARTS, Rank.TWO));

        assertEquals(1, hand.getCards().size());
        assertTrue(hand.getCards().contains(new Card(Suit.CLUBS, Rank.THREE)));
    }

    @Test
    void removeCardThrowsWhenCardMissing() {
        Hand hand = new Hand(cards(new Card(Suit.HEARTS, Rank.TWO)));

        assertThrows(IllegalArgumentException.class,
                () -> hand.removeCard(new Card(Suit.SPADES, Rank.ACE)));
    }

    @Test
    void showMeldRemovesShownCardsFromHand() {
        Hand hand = new Hand(cards(
                new Card(Suit.DIAMONDS, Rank.THREE),
                new Card(Suit.DIAMONDS, Rank.FOUR),
                new Card(Suit.DIAMONDS, Rank.FIVE),
                new Card(Suit.CLUBS, Rank.KING)));

        Meld meld = hand.showMeld(cards(
                new Card(Suit.DIAMONDS, Rank.THREE),
                new Card(Suit.DIAMONDS, Rank.FOUR),
                new Card(Suit.DIAMONDS, Rank.FIVE)));

        assertEquals(Meld.MeldType.RUN, meld.getMeldType());
        assertEquals(1, hand.getCards().size());
        assertTrue(hand.getCards().contains(new Card(Suit.CLUBS, Rank.KING)));
    }

    @Test
    void showMeldThrowsWhenHandDoesNotContainSelectedCards() {
        Hand hand = new Hand(cards(
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.HEARTS, Rank.EIGHT),
                new Card(Suit.HEARTS, Rank.NINE)));

        assertThrows(IllegalArgumentException.class, () -> hand.showMeld(cards(
                new Card(Suit.HEARTS, Rank.SEVEN),
                new Card(Suit.HEARTS, Rank.EIGHT),
                new Card(Suit.CLUBS, Rank.NINE))));
    }

    @Test
    void showMeldFailureDoesNotRemoveCards() {
        Hand hand = new Hand(cards(
                new Card(Suit.HEARTS, Rank.THREE),
                new Card(Suit.HEARTS, Rank.FIVE),
                new Card(Suit.HEARTS, Rank.SIX)));

        assertThrows(IllegalArgumentException.class, () -> hand.showMeld(cards(
                new Card(Suit.HEARTS, Rank.THREE),
                new Card(Suit.HEARTS, Rank.FIVE),
                new Card(Suit.HEARTS, Rank.SIX))));

        assertEquals(3, hand.getCards().size());
    }

    @Test
    void returnMeldToHandResetsAssignedJokerToDefault() {
        Hand hand = new Hand(cards());

        hand.returnMeldToHand(cards(
                Card.createAssignedJoker(Suit.SPADES, Rank.ACE),
                new Card(Suit.HEARTS, Rank.TEN)));

        assertEquals(2, hand.getCards().size());
        assertTrue(hand.getCards().contains(Card.createJoker()));
        assertTrue(hand.getCards().contains(new Card(Suit.HEARTS, Rank.TEN)));
    }

    @Test
    void meldCombinationsFindsMultipleDisjointMeldsRecursively() {
        Hand hand = new Hand(cards(
                new Card(Suit.HEARTS, Rank.THREE),
                new Card(Suit.HEARTS, Rank.FOUR),
                new Card(Suit.HEARTS, Rank.FIVE),
                new Card(Suit.CLUBS, Rank.NINE),
                new Card(Suit.DIAMONDS, Rank.NINE),
                new Card(Suit.SPADES, Rank.NINE)));

        List<List<Meld>> combinations = hand.meldCombinations();

        assertFalse(combinations.isEmpty());
        assertTrue(hasMeldTypes(combinations, Meld.MeldType.RUN));
        assertTrue(hasMeldTypes(combinations, Meld.MeldType.SET));
        assertTrue(hasMeldTypes(combinations, Meld.MeldType.RUN, Meld.MeldType.SET));
    }

    @Test
    void meldCombinationsWithCanUseAdditionalCard() {
        Hand hand = new Hand(cards(
                new Card(Suit.HEARTS, Rank.THREE),
                new Card(Suit.HEARTS, Rank.FOUR)));

        List<List<Meld>> withoutExtra = hand.meldCombinations();
        List<List<Meld>> withExtra = hand.meldCombinationsWith(new Card(Suit.HEARTS, Rank.FIVE));

        assertTrue(withoutExtra.isEmpty());
        assertTrue(hasMeldTypes(withExtra, Meld.MeldType.RUN));
    }

    private static boolean hasMeldTypes(List<List<Meld>> combinations, Meld.MeldType... meldTypes) {
        for (List<Meld> combination : combinations) {
            if (combination.size() != meldTypes.length) {
                continue;
            }

            List<Meld.MeldType> found = new ArrayList<>();
            for (Meld meld : combination) {
                found.add(meld.getMeldType());
            }

            for (Meld.MeldType expectedType : meldTypes) {
                if (!found.remove(expectedType)) {
                    found.clear();
                    break;
                }
            }

            if (found.isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
