package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.betting.BettingStructure
import com.aaronchancey.poker.kpoker.core.CardVisibility
import com.aaronchancey.poker.kpoker.evaluation.HandEvaluationRule
import com.aaronchancey.poker.kpoker.game.PokerGame
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.rake.RakeCalculator

/**
 * The data that describes one poker variant: its shape, its player limits, and
 * how to score a hand. Each `GameVariant` constant carries one `GameMetaData`,
 * so a variant is described by data, not by a `when` branch in each caller.
 *
 * The betting structure is not here. It is a separate axis that pairs with any
 * variant. See [BettingStructure] and the game builder that joins the two.
 */
interface GameMetaData {
    /** The display name, for example "Omaha Hi-Lo". */
    val name: String

    /** The number of private cards dealt to each player. */
    val holeCardCount: Int

    /** `true` if the variant deals shared community cards. */
    val usesCommunityCards: Boolean

    /** The least number of players the variant needs. */
    val minPlayers: Int

    /** The most players the variant seats. */
    val maxPlayers: Int

    /** A short human-readable summary of the rules. */
    val description: String

    /** How to score the high hand, and the low hand for a split-pot variant. */
    val handEvaluationRule: HandEvaluationRule

    /**
     * Visibility pattern for dealt hole cards.
     *
     * Each element corresponds to a card position in the deal order:
     * - [CardVisibility.PRIVATE]: Face-down, only visible to the card owner
     * - [CardVisibility.PUBLIC]: Face-up, visible to all players
     *
     * Default is all cards face-down (suitable for Hold'em, Omaha).
     * Stud variants override this with mixed patterns like [PRIVATE, PRIVATE, PUBLIC].
     */
    val dealingPattern: List<CardVisibility>
        get() = List(holeCardCount) { CardVisibility.PRIVATE }
}
