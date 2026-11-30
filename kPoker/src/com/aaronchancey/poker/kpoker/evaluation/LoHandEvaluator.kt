package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.core.HandRank
import com.aaronchancey.poker.kpoker.core.Rank

/**
 * Scores lowball (Lo) hands with an 8-or-better qualifier. The ace counts as 1.
 *
 * Lo keeps the same selection rule as the matching high game, but it scores and
 * ranks differently: the best Lo hand is the lowest set of five distinct ranks,
 * all 8 or lower. Omaha Hi-Lo constructs this with [CardSelection.TwoPlusThree];
 * a non-Omaha lowball game uses the default [CardSelection.AnyFive].
 *
 * @param selection The rule for legal 5-card sets.
 */
class LoHandEvaluator(
    private val selection: CardSelection,
) : HandEvaluator {

    override fun evaluate(cards: List<Card>): EvaluatedHand {
        require(cards.size == 5) { "Lo hand evaluation requires exactly 5 cards" }
        return evaluateLoHand(cards)
    }

    override fun findBestHand(holeCards: List<Card>, communityCards: List<Card>): EvaluatedHand? {
        val best = selection.candidates(holeCards, communityCards)
            .map { evaluateLoHand(it) }
            .filter { isQualifying(it) }
            .minWithOrNull { a, b -> compare(a, b) }

        return best
    }

    private fun evaluateLoHand(cards: List<Card>): EvaluatedHand {
        // For Lo hands, the ace is low (value 1).
        val sortedByLowValue = cards.sortedBy { if (it.rank == Rank.ACE) 1 else it.rank.value }
        return EvaluatedHand(HandRank.HIGH_CARD, sortedByLowValue)
    }

    companion object {
        /**
         * Tests the 8-or-better qualifier for a Lo hand.
         *
         * @param hand A 5-card hand.
         * @return `true` if the five ranks are distinct and the highest is 8 or
         *   lower. The ace counts as 1.
         */
        fun isQualifying(hand: EvaluatedHand): Boolean {
            // 8-or-better qualification: five distinct ranks, highest no more than 8.
            val values = hand.cards.map { if (it.rank == Rank.ACE) 1 else it.rank.value }
            return values.distinct().size == 5 && (values.maxOrNull() ?: 100) <= 8
        }

        /**
         * Compares two Lo hands. A lower hand is the better hand.
         *
         * The comparison reads the ranks from high to low. The ace counts as 1.
         *
         * @param a The first Lo hand.
         * @param b The second Lo hand.
         * @return A negative value if [a] is the better (lower) hand, a positive
         *   value if [b] is better, or 0 if the two hands are equal.
         */
        fun compare(a: EvaluatedHand, b: EvaluatedHand): Int {
            val aValues = a.cards.map { if (it.rank == Rank.ACE) 1 else it.rank.value }.sortedDescending()
            val bValues = b.cards.map { if (it.rank == Rank.ACE) 1 else it.rank.value }.sortedDescending()

            for (i in aValues.indices) {
                if (i >= bValues.size) break
                val diff = aValues[i].compareTo(bValues[i])
                if (diff != 0) return diff
            }
            return 0
        }
    }
}
