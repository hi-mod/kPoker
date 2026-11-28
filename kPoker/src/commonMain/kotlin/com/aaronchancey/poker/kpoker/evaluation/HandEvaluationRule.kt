package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card

/**
 * The complete hand-evaluation rule for one variant: how to score the high
 * hand and, for a split-pot variant, how to score the qualifying low hand.
 *
 * This is the single source of truth. The showdown strategy, the equity
 * calculator, and the hand-description UI all read their evaluators from here,
 * so the 2+3 selection and the hi/lo pairing are each stated once.
 *
 * @property highEvaluator The evaluator for the high hand.
 * @property loEvaluator The evaluator for the qualifying low hand, or `null`
 *   for a variant that does not split the pot.
 */
data class HandEvaluationRule(
    val highEvaluator: HandEvaluator,
    val loEvaluator: HandEvaluator? = null,
) {
    /** `true` if the variant splits the pot between a high and a low hand. */
    val hasLow: Boolean get() = loEvaluator != null
}

/**
 * Finds one player's best high hand and best qualifying low hand in a single
 * call, so each caller does not repeat the hi/lo selection.
 *
 * The high hand is always present at a showdown. The low hand is `null` when
 * the variant has no low game, or when no 5-card set qualifies for the low.
 *
 * @param holeCards The player's private cards.
 * @param communityCards The shared board cards.
 * @return The player's best high hand and best qualifying low hand.
 * @throws IllegalStateException if the high evaluator makes no hand. This
 *   cannot happen at a 5-card showdown.
 */
fun HandEvaluationRule.bestHands(
    holeCards: List<Card>,
    communityCards: List<Card>,
): ShowdownHands = ShowdownHands(
    hi = highEvaluator.findBestHand(holeCards, communityCards) ?: error("no players at showdown"),
    lo = loEvaluator?.findBestHand(holeCards, communityCards),
)
