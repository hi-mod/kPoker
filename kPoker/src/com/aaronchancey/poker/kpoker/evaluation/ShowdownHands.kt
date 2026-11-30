package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.EvaluatedHand

/**
 * One player's best hands at a showdown: the high hand, and the low hand for a
 * split-pot variant.
 *
 * The high hand is always present. The low hand is `null` when the variant has
 * no low game, or when the player makes no qualifying low. See
 * [HandEvaluationRule.bestHands].
 *
 * @property hi The player's best high hand.
 * @property lo The player's best qualifying low hand, or `null` if there is none.
 */
data class ShowdownHands(
    val hi: EvaluatedHand,
    val lo: EvaluatedHand?,
)
