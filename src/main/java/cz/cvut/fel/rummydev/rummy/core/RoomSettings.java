package cz.cvut.fel.rummydev.rummy.core;

import org.jetbrains.annotations.Nullable;

/**
 * Rule-level configuration parameters for a specific Rummy variant.
 *
 * @param deckCount              number of standard 52-card decks used in the game
 * @param jokerCount             total number of jokers included across all decks
 * @param cardsPerPlayer         number of cards dealt to each player at the start of the round
 * @param seed                   shuffle RNG seed; not sent to clients
 * @param canDrawFromDiscardPile whether a player may draw the top card from the discard pile
 * @param mustUseDrawnDiscard    whether a drawn discard pile card must be immediately used in a meld
 * @param canReuseJoker          whether a joker already placed in a meld can be reclaimed by substitution
 * @param minInitialMeldPoints   minimum point value required for a player's first meld
 * @param requirePureSequence    whether at least one meld must be a pure sequence without jokers
 * @param requiredSequences      minimum number of sequences required for a valid declaration
 * @param requiredPureSequences  minimum number of pure (joker-free) sequences required
 * @param mustDiscardToWin       whether a player must discard as the final action to win
 */
public record RoomSettings(int roundCount, int deckCount, int jokerCount, int cardsPerPlayer, @Nullable Integer seed,
        boolean canDrawFromDiscardPile, boolean mustUseDrawnDiscard, boolean canReuseJoker, int minInitialMeldPoints,
        boolean requirePureSequence, int requiredSequences, int requiredPureSequences, boolean mustDiscardToWin) {
    // Scala Quaranta is the base version because that's the one the author is the most familiar with.
    public enum RummyVariant {
        SCALA_40, ITALIAN_RAMINO, RUMINO, GIN_RUMMY, INDIAN_RUMMY, KALOOKI, CHINCHON, CONQUIAN
    }

    public static RoomSettings forVariant(RummyVariant variant, int roundCount, int seed) {
        return switch (variant) {
        // https://www.rummyrulebook.com/pages/scala-quaranta/
        case SCALA_40 -> new RoomSettings(roundCount, 2, 4, 13, seed, true, false, true, 40, false, 0, 0, true);
        // https://it.wikipedia.org/wiki/Ramino
        case ITALIAN_RAMINO -> new RoomSettings(roundCount, 2, 4, 7, seed, true, false, true, 0, false, 0, 0, false);
        // https://en.wikipedia.org/wiki/Rumino
        case RUMINO -> new RoomSettings(roundCount, 2, 4, 7, seed, true, false, true, 0, false, 0, 0, false);
        // https://en.wikipedia.org/wiki/Gin_rummy
        case GIN_RUMMY -> new RoomSettings(roundCount, 1, 0, 10, seed, true, false, false, 0, false, 0, 0, true);
        // https://en.wikipedia.org/wiki/Indian_rummy
        case INDIAN_RUMMY -> new RoomSettings(roundCount, 2, 4, 13, seed, true, false, true, 0, true, 2, 1, true);
        // https://en.wikipedia.org/wiki/Kalooki
        case KALOOKI -> new RoomSettings(roundCount, 3, 6, 13, seed, true, false, true, 0, false, 0, 0, false);
        // https://en.wikipedia.org/wiki/Chinch%C3%B3n_(card_game)
        case CHINCHON -> new RoomSettings(roundCount, 1, 0, 7, seed, true, false, false, 0, false, 0, 0, true);
        // https://en.wikipedia.org/wiki/Conquian
        case CONQUIAN -> new RoomSettings(roundCount, 1, 0, 10, seed, false, false, false, 0, false, 0, 0, false);
        };
    }

    public RoomSettings hideSeed() {
        return new RoomSettings(roundCount, deckCount, jokerCount, cardsPerPlayer, null, canDrawFromDiscardPile, mustUseDrawnDiscard, canReuseJoker, minInitialMeldPoints, requirePureSequence, requiredSequences, requiredPureSequences, mustDiscardToWin);
    }
}