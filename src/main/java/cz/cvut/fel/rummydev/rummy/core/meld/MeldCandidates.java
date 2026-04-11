package cz.cvut.fel.rummydev.rummy.core.meld;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import cz.cvut.fel.rummydev.rummy.core.Card;

///* Find */
public final class MeldCandidates {
    private MeldCandidates() {
    }

    /** Returns all non-overlapping meld combinations that can be built from the given cards. */
    public static List<List<Meld>> meldCombinations(List<Card> cards) {
        List<Candidate> candidates = findMeldCandidates(cards);
        List<List<Meld>> combinations = new ArrayList<>();
        collectCombinations(candidates, 0, 0L, new ArrayList<>(), combinations);
        return combinations;
    }

    /** Returns all meld combinations after adding one extra card to the provided cards. */
    public static List<List<Meld>> meldCombinationsWith(List<Card> cards, Card card) {
        List<Card> cardsWithExtra = new ArrayList<>(cards);
        cardsWithExtra.add(card);
        return meldCombinations(cardsWithExtra);
    }

    private static void collectCombinations(List<Candidate> candidates, int startCandidateIndex,
            long usedCardMask, List<Meld> current, List<List<Meld>> out) {
        for (int i = startCandidateIndex; i < candidates.size(); i++) {
            Candidate candidate = candidates.get(i);
            if ((usedCardMask & candidate.cardMask()) != 0L) {
                continue;
            }

            current.add(candidate.meld());
            out.add(new ArrayList<>(current));
            collectCombinations(candidates, i + 1, usedCardMask | candidate.cardMask(), current, out);
            current.remove(current.size() - 1);
        }
    }

    private static List<Candidate> findMeldCandidates(List<Card> cards) {
        List<Candidate> candidates = new ArrayList<>();
        Set<Long> seenMasks = new HashSet<>();

        for (int size = 3; size <= cards.size(); size++) {
            collectSubsetMelds(cards, size, 0, new ArrayList<>(), candidates, seenMasks);
        }

        return candidates;
    }

    private static void collectSubsetMelds(List<Card> cards, int remainingToPick, int start,
            List<Integer> currentIndices, List<Candidate> out, Set<Long> seenMasks) {
        if (remainingToPick == 0) {
            List<Card> subset = new ArrayList<>();
            for (int idx : currentIndices) {
                subset.add(cards.get(idx));
            }

            long cardMask = toIndexMask(currentIndices);

            try {
                Meld meld = Meld.createMeld(subset);
                if (seenMasks.add(cardMask)) {
                    out.add(new Candidate(meld, cardMask));
                }
            } catch (IllegalArgumentException ignored) {
                // Not a valid meld for this subset.
            }
            return;
        }

        for (int i = start; i <= cards.size() - remainingToPick; i++) {
            currentIndices.add(i);
            collectSubsetMelds(cards, remainingToPick - 1, i + 1, currentIndices, out, seenMasks);
            currentIndices.remove(currentIndices.size() - 1);
        }
    }

    private static long toIndexMask(List<Integer> indices) {
        long mask = 0L;
        for (int index : indices) {
            if (index >= Long.SIZE) {
                throw new IllegalArgumentException("Cannot encode more than 64 cards in one search");
            }
            mask |= 1L << index;
        }
        return mask;
    }

    private record Candidate(Meld meld, long cardMask) {
    }
}
