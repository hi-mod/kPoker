package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.Collections.combinations

/**
 * A variant's rule for which 5-card sets a player can legally make from their
 * private cards and the shared board.
 *
 * This is the part of hand evaluation that changes between variants. Texas
 * Hold'em lets a player use any five cards; Omaha forces exactly two hole cards
 * and three community cards. A `HandEvaluator` gets its candidate hands from a
 * `CardSelection`, so a new variant is a new rule here, not a new combination loop.
 */
fun interface CardSelection {
    /**
     * Enumerates every legal 5-card hand from [holeCards] and [communityCards].
     *
     * @param holeCards The player's private cards.
     * @param communityCards The shared board cards (empty for draw or stud).
     * @return A lazy sequence of 5-card candidate hands.
     */
    fun candidates(holeCards: List<Card>, communityCards: List<Card>): Sequence<List<Card>>

    companion object {
        /**
         * Any five of the player's cards and the board combined. Used by Texas
         * Hold'em, and later by draw and stud (where the board is empty).
         */
        val AnyFive = CardSelection { holeCards, communityCards ->
            combinations(holeCards + communityCards, 5)
        }

        /**
         * Exactly two hole cards and three community cards. The Omaha rule.
         */
        val TwoPlusThree = CardSelection { holeCards, communityCards ->
            combinations(holeCards, 2).flatMap { hole ->
                combinations(communityCards, 3).map { community -> hole + community }
            }
        }
    }
}
