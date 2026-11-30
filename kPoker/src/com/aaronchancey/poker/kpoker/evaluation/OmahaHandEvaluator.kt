package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.Collections.combinations
import com.aaronchancey.poker.kpoker.core.EvaluatedHand

/**
 * Scores Omaha high hands. A player must use exactly 2 hole cards and 3
 * community cards. The 2+3 rule lives in [CardSelection.TwoPlusThree]; this
 * evaluator only scores candidates and keeps the best.
 *
 * @param baseEvaluator The 5-card scorer. The default detects flushes and straights.
 * @param selection The rule for legal 5-card sets. The default is the Omaha 2+3 rule.
 */
class OmahaHandEvaluator(
    private val baseEvaluator: HandEvaluator = StandardHandEvaluator(),
    private val selection: CardSelection = CardSelection.TwoPlusThree,
) : HandEvaluator {

    override fun evaluate(cards: List<Card>): EvaluatedHand = baseEvaluator.evaluate(cards)

    /**
     * Returns the strongest hand from the legal 5-card sets of [selection].
     *
     * @param holeCards The player's private cards.
     * @param communityCards The shared board cards.
     * @return The best high hand.
     * @throws NoSuchElementException if the cards make no legal 5-card set.
     */
    override fun findBestHand(holeCards: List<Card>, communityCards: List<Card>): EvaluatedHand {
        val best = selection.candidates(holeCards, communityCards)
            .maxOf { baseEvaluator.evaluate(it) }
        return best
    }

    /**
     * Omaha partial evaluation respects the "use exactly 2 hole cards" rule.
     * It scores all 2-card combinations and returns the best one.
     */
    override fun evaluatePartial(cards: List<Card>): EvaluatedHand? {
        if (cards.isEmpty()) return null
        if (cards.size <= 2) return baseEvaluator.evaluatePartial(cards)

        // With 3+ hole cards, find the best 2-card combination.
        return combinations(cards, 2)
            .mapNotNull { baseEvaluator.evaluatePartial(it) }
            .maxOrNull()
    }
}
