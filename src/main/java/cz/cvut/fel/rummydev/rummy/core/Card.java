package cz.cvut.fel.rummydev.rummy.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jetbrains.annotations.NotNull;

/** Immutable card value with optional joker flag. */
public record Card(Suit suit, Rank rank, boolean isJoker) {
    public enum Suit {
        HEARTS("H"),
        DIAMONDS("D"),
        CLUBS("C"),
        SPADES("S");

        public final String symbol;

        Suit(String symbol) {
            this.symbol = symbol;
        }
    }

    public enum Rank {
        ACE("A", 1),
        TWO("2", 2),
        THREE("3", 3),
        FOUR("4", 4),
        FIVE("5", 5),
        SIX("6", 6),
        SEVEN("7", 7),
        EIGHT("8", 8),
        NINE("9", 9),
        TEN("T", 10),
        JACK("J", 11),
        QUEEN("Q", 12),
        KING("K", 13);

        public final String symbol;
        public final int value;

        Rank(String symbol, int value) {
            this.symbol = symbol;
            this.value = value;
        }
    }

    /** Creates a non-joker card with the given suit and rank. */
    public Card(Suit suit, Rank rank) {
        this(suit, rank, false);
    }

    /** Creates an unassigned joker card. */
    public static Card createJoker() {
        return new Card(null, null, true);
    }
    /** Creates a hidden card placeholder used for unknown cards. */
    public static Card createUnknown() {
        return new Card(null, null, false);
    }

    /** Creates a joker temporarily assigned to a concrete suit and rank. */
    public static Card createAssignedJoker(Suit newSuit, Rank newRank) {
        return new Card(newSuit, newRank, true);
    }

    @JsonIgnore
    /** Returns true when this card is a joker without an assigned rank/suit. */
    public boolean isDefaultJoker() {
        return isJoker && (suit == null || rank == null);
    }

    @JsonIgnore
    /** Returns true when this card does not expose rank or suit information. */
    public boolean isUnknown() {
        return suit == null || rank == null;
    }

    /** Returns a compact textual representation of this card. */
    public @NotNull String toString() {
        if (isJoker) {
            if (isDefaultJoker()) {
                return "Jkr";
            }
            return "Jkr(" + rank.symbol + suit.symbol + ")";
        } else if (isUnknown()) {
            return "?";
        }else {
            return rank.symbol + suit.symbol;
        }
    }

    @JsonIgnore
    /** Returns the numeric rank value used for scoring, or 0 for unknown cards. */
    public int getValue() {
        return rank != null ? rank.value : 0;
    }

    @JsonIgnore
    /** Returns the image file name corresponding to this card. */
    public String imageFileName() {
        if (isDefaultJoker()) {
            return "JK.png";
        }
        if (isUnknown()) {
            return "BACK.png";
        }
        return rank.symbol + suit.symbol.toUpperCase() + ".png";
    }

    /** Encodes a card into an integer identifier for compact comparisons. */
    public static int cardToInt(Card card) {
        if (card.isDefaultJoker()) {
            return 0;
        }
        if (card.isUnknown()) {
            return -1;
        }

        int suitOffset = switch (card.suit()) {
        case HEARTS -> 0;
        case DIAMONDS -> 13;
        case CLUBS -> 26;
        case SPADES -> 39;
        };
        int value = suitOffset + card.rank().value;
        if (card.isJoker()) {
            return 100 + value;
        }
        return value;
    }
}
