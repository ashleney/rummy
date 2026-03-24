package cz.cvut.fel.rummydev.rummy.core.meld;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import cz.cvut.fel.rummydev.rummy.core.Card;
import cz.cvut.fel.rummydev.rummy.core.Card.Rank;
import cz.cvut.fel.rummydev.rummy.core.Card.Suit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MeldCreationTest {

    private static List<Card> cards(Card... cards) {
        return new ArrayList<>(List.of(cards));
    }

    @Test
    void createsAceLowRunInSameSuit() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.HEARTS, Rank.ACE),
            new Card(Suit.HEARTS, Rank.TWO),
            new Card(Suit.HEARTS, Rank.THREE),
            new Card(Suit.HEARTS, Rank.FOUR)));

        assertEquals(Meld.MeldType.RUN, meld.getMeldType());
        assertIterableEquals(List.of(Rank.ACE, Rank.TWO, Rank.THREE, Rank.FOUR),
            meld.getCards().stream().map(Card::rank).toList());
    }

    @Test
    void createsAceHighRunInSameSuit() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.SPADES, Rank.QUEEN),
            new Card(Suit.SPADES, Rank.KING),
            new Card(Suit.SPADES, Rank.ACE)));

        assertEquals(Meld.MeldType.RUN, meld.getMeldType());
        assertIterableEquals(List.of(Rank.QUEEN, Rank.KING, Rank.ACE),
            meld.getCards().stream().map(Card::rank).toList());
    }

    @Test
    void createsSetFromSameRankDifferentSuits() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.HEARTS, Rank.SEVEN),
            new Card(Suit.SPADES, Rank.SEVEN),
            new Card(Suit.DIAMONDS, Rank.SEVEN)));

        assertEquals(Meld.MeldType.SET, meld.getMeldType());
    }

    @Test
    void rejectsMeldWithTooFewCards() {
        assertThrows(IllegalArgumentException.class, () -> Meld.createMeld(cards(
            new Card(Suit.CLUBS, Rank.FIVE),
            new Card(Suit.CLUBS, Rank.SIX))));
    }

    @Test
    void rejectsRunWithGapInSequence() {
        assertThrows(IllegalArgumentException.class, () -> Meld.createMeld(cards(
            new Card(Suit.HEARTS, Rank.THREE),
            new Card(Suit.HEARTS, Rank.FIVE),
            new Card(Suit.HEARTS, Rank.SIX))));
    }

    @Test
    void createsRunUsingSingleJoker() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.DIAMONDS, Rank.THREE),
            Card.createJoker(),
            new Card(Suit.DIAMONDS, Rank.FIVE)));

        assertEquals(Meld.MeldType.RUN, meld.getMeldType());
        assertIterableEquals(List.of(Rank.THREE, Rank.FOUR, Rank.FIVE),
            meld.getCards().stream().map(Card::rank).toList());
    }

    @Test
    void createsSetUsingSingleJoker() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.CLUBS, Rank.JACK),
            new Card(Suit.HEARTS, Rank.JACK),
            Card.createJoker()));

        assertEquals(Meld.MeldType.SET, meld.getMeldType());
    }

    @Test
    void addCardRejectsInvalidExtensionAndPreservesOriginalMeld() {
        Meld meld = Meld.createMeld(cards(
            new Card(Suit.DIAMONDS, Rank.NINE),
            new Card(Suit.DIAMONDS, Rank.TEN),
            new Card(Suit.DIAMONDS, Rank.JACK)));

        assertThrows(IllegalArgumentException.class, () -> meld.addCard(new Card(Suit.HEARTS, Rank.QUEEN)));
        assertEquals(3, meld.getCards().size());
        assertIterableEquals(List.of(Rank.NINE, Rank.TEN, Rank.JACK),
            meld.getCards().stream().map(Card::rank).toList());
    }

    @Test
    void rejectsRunWithMixedSuits() {
        assertThrows(IllegalArgumentException.class, () -> Meld.createMeld(cards(
            new Card(Suit.HEARTS, Rank.ACE),
            new Card(Suit.CLUBS, Rank.TWO),
            new Card(Suit.HEARTS, Rank.THREE))));
    }
}