package cz.cvut.fel.rummydev.rummy.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jetbrains.annotations.NotNull;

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

    /** Standard constructor for regular cards */
    public Card(Suit suit, Rank rank) {
        this(suit, rank, false);
    }

    public static Card createJoker() {
        return new Card(null, null, true);
    }
    public static Card createUnknown() {
        return new Card(null, null, false);
    }

    public static Card createAssignedJoker(Suit newSuit, Rank newRank) {
        return new Card(newSuit, newRank, true);
    }

    @JsonIgnore
    public boolean isDefaultJoker() {
        return isJoker && (suit == null || rank == null);
    }

    @JsonIgnore
    public boolean isUnknown() {
        return suit == null || rank == null;
    }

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
    public int getValue() {
        return rank != null ? rank.value : 0;
    }

    @JsonIgnore
    public String imageFileName() {
        if (isDefaultJoker()) {
            return "JK.png";
        }
        if (isUnknown()) {
            return "BACK.png";
        }
        return rank.symbol + suit.symbol.toUpperCase() + ".png";
    }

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
