package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.variants.GameMetaData

/**
 * The rules of one poker variant at a showdown.
 *
 * A strategy carries the variant [metadata] and its [gameVariant] identity, and
 * it picks the winners from the shown hands. The shared showdown steps come
 * from [ShowdownOps], which a strategy holds by delegation.
 */
interface VariantStrategy : ShowdownOps {
    /** The data that describes the variant. */
    val metadata: GameMetaData

    /** The variant identity, for example [GameVariant.OMAHA_HI_LO]. */
    val gameVariant: GameVariant

    /**
     * Picks the winners from the hands that players show.
     *
     * @param state The game state at the showdown.
     * @return One [Winner] for each player who wins a pot or a part of a pot.
     */
    fun evaluateHands(state: GameState): List<Winner>
}

/**
 * The showdown steps that every variant shares: the common end conditions, and
 * the split of a pot among the winners. A [VariantStrategy] delegates to one
 * instance of these.
 */
interface ShowdownOps {
    /**
     * Returns the winners for the cases that need no hand comparison, or `null`
     * if the strategy must compare hands.
     *
     * The function returns a winner when one player is left, or when no player
     * shows a hand.
     *
     * @param state The game state at the showdown.
     * @return The winners, or `null` if the strategy must compare hands.
     */
    fun checkCommonWinners(state: GameState): List<Winner>?

    /**
     * Splits each pot among the eligible winners.
     *
     * @param state The game state. The pots come from its pot manager.
     * @param winners The winners and the hands that win.
     * @param potPortion The part of each pot to award, from 0.0 to 1.0. Use a
     *   value below 1.0 for one side of a split-pot game.
     * @param potTypeSuffix A suffix for the pot type label, for example "-hi".
     * @return One [Winner] for each eligible winner in each pot.
     */
    fun awardPot(
        state: GameState,
        winners: List<Pair<PlayerState, EvaluatedHand>>,
        potPortion: Double = 1.0,
        potTypeSuffix: String = "",
    ): List<Winner>
}
