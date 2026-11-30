package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.EvaluatedHand

/**
 * Scores poker hands for one variant.
 *
 * An evaluator carries only operations that every variant can honor. It does
 * not take an undifferentiated pile of cards, because variants such as Omaha
 * need to know which cards are hole cards and which are community cards. The
 * selection rule lives in a [CardSelection].
 */
interface HandEvaluator {
    /**
     * Scores exactly 5 cards.
     *
     * @param cards Exactly 5 cards.
     * @return The hand these 5 cards make.
     */
    fun evaluate(cards: List<Card>): EvaluatedHand

    /**
     * Finds the single best hand from a player's hole cards and the shared
     * board, under this variant's selection rule.
     *
     * A high evaluator scores every legal 5-card set and keeps the strongest.
     * A Lo evaluator keeps the lowest qualifying set. Hi and Lo are separate
     * evaluators; one evaluator never returns both. See [HandEvaluationRule]
     * for the hi/lo pairing.
     *
     * @param holeCards The player's private cards.
     * @param communityCards The shared board cards.
     * @return The best hand, or `null` if the cards make no legal hand. A Lo
     *   evaluator returns `null` when no 5-card set qualifies (8-or-better).
     */
    fun findBestHand(holeCards: List<Card>, communityCards: List<Card>): EvaluatedHand?

    /**
     * Scores a partial hand (1-4 cards) for pre-flop or early-street UI feedback.
     *
     * With fewer than 5 cards, only certain hand ranks are possible:
     * - 2 cards: HIGH_CARD or ONE_PAIR
     * - 3 cards: HIGH_CARD, ONE_PAIR, or THREE_OF_A_KIND
     * - 4 cards: the above, plus TWO_PAIR or FOUR_OF_A_KIND
     *
     * @param cards The cards to score (1-4 cards).
     * @return The best hand these cards make, or null if there are no cards.
     */
    fun evaluatePartial(cards: List<Card>): EvaluatedHand? = when {
        cards.isEmpty() -> null
        cards.size >= 5 -> evaluate(cards.take(5))
        else -> RankGrouping.evaluate(cards)
    }
}
