package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.core.HandRank

/**
 * Shared rank-grouping evaluation. Scores cards only by rank groups (pairs,
 * trips, quads, full house). It does not detect flushes or straights.
 *
 * Use this for partial hands, or as the final step of 5-card evaluation after
 * a flush and straight check. This logic is variant-independent, so it lives
 * here and not on any one `HandEvaluator`.
 */
object RankGrouping {
    /**
     * Scores [cards] by rank groups only.
     *
     * @param cards The cards to score. Flushes and straights are not detected.
     * @return The best rank-group hand (quads, full house, trips, two pair, pair, or high card).
     */
    fun evaluate(cards: List<Card>): EvaluatedHand {
        val rankGroups = cards.groupBy { it.rank }.values
            .sortedWith(compareByDescending<List<Card>> { it.size }.thenByDescending { it[0].rank.value })
        val groupSizes = rankGroups.map { it.size }

        return when {
            groupSizes[0] == 4 -> EvaluatedHand(
                rank = HandRank.FOUR_OF_A_KIND,
                cards = rankGroups[0],
                kickers = rankGroups.drop(1).flatten(),
            )

            groupSizes[0] == 3 && groupSizes.getOrNull(1) == 2 -> EvaluatedHand(
                rank = HandRank.FULL_HOUSE,
                cards = rankGroups[0] + rankGroups[1],
            )

            groupSizes[0] == 3 -> EvaluatedHand(
                rank = HandRank.THREE_OF_A_KIND,
                cards = rankGroups[0],
                kickers = rankGroups.drop(1).flatten().sortedByDescending { it.rank.value },
            )

            groupSizes[0] == 2 && groupSizes.getOrNull(1) == 2 -> EvaluatedHand(
                rank = HandRank.TWO_PAIR,
                cards = rankGroups[0] + rankGroups[1],
                kickers = rankGroups.drop(2).flatten(),
            )

            groupSizes[0] == 2 -> EvaluatedHand(
                rank = HandRank.ONE_PAIR,
                cards = rankGroups[0],
                kickers = rankGroups.drop(1).flatten().sortedByDescending { it.rank.value },
            )

            else -> {
                val sorted = cards.sortedByDescending { it.rank.value }
                EvaluatedHand(
                    rank = HandRank.HIGH_CARD,
                    cards = sorted.take(1),
                    kickers = sorted.drop(1),
                )
            }
        }
    }
}
