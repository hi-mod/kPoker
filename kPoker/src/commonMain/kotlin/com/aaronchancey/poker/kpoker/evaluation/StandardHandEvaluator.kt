package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.core.HandRank
import com.aaronchancey.poker.kpoker.core.Rank

/**
 * Scores standard high hands. It detects straights and flushes, then uses
 * [RankGrouping] for pairs, trips, quads, and full houses.
 *
 * The [selection] rule decides which 5-card sets are legal. The default
 * [CardSelection.AnyFive] fits Texas Hold'em and other games that use any five
 * cards. A 2+3 game passes [CardSelection.TwoPlusThree].
 *
 * @param selection The rule for legal 5-card sets.
 */
class StandardHandEvaluator(
    private val selection: CardSelection = CardSelection.AnyFive,
) : HandEvaluator {

    override fun evaluate(cards: List<Card>): EvaluatedHand {
        require(cards.size == 5) { "Standard hand evaluation requires exactly 5 cards" }
        return evaluateFiveCardHand(cards)
    }

    override fun findBestHand(holeCards: List<Card>, communityCards: List<Card>): EvaluatedHand? {
        val best = selection.candidates(holeCards, communityCards)
            .maxOfOrNull { evaluateFiveCardHand(it) }
        return best
    }

    private fun evaluateFiveCardHand(cards: List<Card>): EvaluatedHand {
        val sorted = cards.sortedByDescending { it.rank.value }
        val isFlush = cards.map { it.suit }.distinct().size == 1
        val isStraight = isStraight(sorted)

        // Check for straight flush / royal flush
        if (isFlush && isStraight) {
            return if (sorted[0].rank == Rank.ACE && sorted[1].rank == Rank.KING) {
                EvaluatedHand(HandRank.ROYAL_FLUSH, sorted)
            } else {
                EvaluatedHand(HandRank.STRAIGHT_FLUSH, sorted)
            }
        }

        // Check flush before rank groups (flush beats straight, trips, two pair, pair)
        if (isFlush) return EvaluatedHand(HandRank.FLUSH, sorted)

        // Check straight before rank groups (straight beats trips, two pair, pair)
        if (isStraight) return EvaluatedHand(HandRank.STRAIGHT, sorted)

        // Delegate to shared rank-grouping logic for pairs/trips/quads/full house
        return RankGrouping.evaluate(cards)
    }

    private fun isStraight(sorted: List<Card>): Boolean {
        val values = sorted.map { it.rank.value }

        // Check regular straight
        val isRegularStraight = values.zipWithNext().all { (a, b) -> a - b == 1 }
        if (isRegularStraight) return true

        // Check wheel (A-2-3-4-5)
        val wheelValues = listOf(14, 5, 4, 3, 2)
        return values == wheelValues
    }
}
