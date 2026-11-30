package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.evaluation.CardSelection
import com.aaronchancey.poker.kpoker.evaluation.HandEvaluationRule
import com.aaronchancey.poker.kpoker.evaluation.LoHandEvaluator
import com.aaronchancey.poker.kpoker.evaluation.OmahaHandEvaluator
import com.aaronchancey.poker.kpoker.evaluation.StandardHandEvaluator

/** Omaha high. Each player gets 4 hole cards and uses exactly 2 of them with 3 board cards. */
object OmahaMetaData : GameMetaData {
    override val name = "Omaha"
    override val holeCardCount = 4
    override val usesCommunityCards = true
    override val minPlayers = 2
    override val maxPlayers = 10
    override val handEvaluationRule = HandEvaluationRule(highEvaluator = OmahaHandEvaluator(selection = CardSelection.TwoPlusThree))
    override val description = "Each player receives 4 hole cards. " +
        "Must use exactly 2 hole cards and 3 community cards."
}

/** Omaha split-pot. The pot splits between the best high hand and the best qualifying low (8-or-better). */
object OmahaHiLoMetaData : GameMetaData {
    override val name = "Omaha Hi-Lo"
    override val holeCardCount = 4
    override val usesCommunityCards = true
    override val minPlayers = 2
    override val maxPlayers = 10
    override val handEvaluationRule = HandEvaluationRule(
        highEvaluator = OmahaHandEvaluator(selection = CardSelection.TwoPlusThree),
        loEvaluator = LoHandEvaluator(selection = CardSelection.TwoPlusThree),
    )
    override val description = "Omaha split pot variant. " +
        "Best high hand splits with best qualifying low hand (8 or better)."
}

/** Texas Hold'em. Each player gets 2 hole cards and makes the best 5-card hand from any of the 7 cards. */
object TexasHoldemMetaData : GameMetaData {
    override val name = "Texas Hold'em"
    override val holeCardCount = 2
    override val usesCommunityCards = true
    override val minPlayers = 2
    override val maxPlayers = 10
    override val handEvaluationRule = HandEvaluationRule(highEvaluator = StandardHandEvaluator(selection = CardSelection.AnyFive))
    override val description = "Each player receives 2 hole cards. " +
        "5 community cards are dealt. Best 5-card hand wins using any combination."
}
