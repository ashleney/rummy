package cz.cvut.fel.rummydev.rummy.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomSettingsTest {

    @Test
    void matchingPresetVariationIgnoresSeed() {
        RoomSettings base = RoomSettings.forVariant(RoomSettings.RummyVariant.SCALA_40, 2, 123);
        RoomSettings sameRulesDifferentSeed = new RoomSettings(
                base.roundCount(),
                base.deckCount(),
                base.jokerCount(),
                base.cardsPerPlayer(),
                999,
                base.canDrawFromDiscardPile(),
                base.mustUseDrawnDiscard(),
                base.canReuseJoker(),
                base.minInitialMeldPoints(),
                base.requirePureSequence(),
                base.requiredSequences(),
                base.requiredPureSequences(),
                base.mustDiscardToWin()
        );

        assertEquals(RoomSettings.RummyVariant.SCALA_40, sameRulesDifferentSeed.matchingPresetVariation().orElseThrow());
    }

    @Test
    void matchingPresetVariationReturnsEmptyForCustomRules() {
        RoomSettings custom = new RoomSettings(
                3,
                2,
                3,
                11,
                42,
                true,
                true,
                false,
                10,
                true,
                2,
                1,
                true
        );

        assertTrue(custom.matchingPresetVariation().isEmpty());
    }
}
