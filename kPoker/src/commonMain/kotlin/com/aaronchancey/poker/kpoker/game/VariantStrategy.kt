package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.variants.PokerVariant

interface VariantStrategy : ShowdownOps {
    val metadata: PokerVariant
    val gameVariant: GameVariant

    fun evaluateHands(state: GameState): List<Winner>
}

interface ShowdownOps {
    fun checkCommonWinners(state: GameState): List<Winner>?

    fun awardPot(
        state: GameState,
        winners: List<Pair<PlayerState, EvaluatedHand>>,
        potPortion: Double = 1.0,
        potTypeSuffix: String = "",
    ): List<Winner>
}
