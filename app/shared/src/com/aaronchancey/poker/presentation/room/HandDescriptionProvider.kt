package com.aaronchancey.poker.presentation.room

import com.aaronchancey.poker.kpoker.evaluation.bestHands
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.player.PlayerId

/**
 * Provides human-readable hand descriptions for the current player.
 *
 * Extracts hand evaluation logic from the ViewModel to improve testability
 * and keep the ViewModel focused on state coordination.
 */
class HandDescriptionProvider {

    /**
     * Generates a human-readable description of the player's current hand.
     *
     * Behavior varies by game phase:
     * - **Pre-flop** (< 3 community cards): Evaluates hole cards only using [evaluatePartial]
     * - **Post-flop** (≥ 3 community cards): Evaluates best 5-card hand from available cards
     *
     * @param gameState Current game state containing community cards and player hands
     * @param playerId The player whose hand to describe
     * @return Hand description (e.g., "Pair of Aces") or empty string if unavailable
     */
    fun getHandDescription(gameState: GameState?, playerId: PlayerId?): String {
        if (gameState == null || playerId == null) return ""

        val communityCards = gameState.communityCards
        val holeCards = gameState.activePlayers
            .firstOrNull { it.player.id == playerId }
            ?.holeCards
            ?: return ""

        if (holeCards.isEmpty()) return ""

        return try {
            val variant = gameState.variant
            val evaluator = variant.gameMetaData.handEvaluationRule

            if (communityCards.size >= 3) {
                // Post-flop: full hand evaluation. Each evaluator applies its own
                // selection rule, so the same structured call works for every variant.
                val bestHands = evaluator.bestHands(holeCards, communityCards)
                buildString {
                    append("High: ${bestHands.hi.description() }")
                    appendLine()
                    if (bestHands.lo != null) {
                        append("Low: ${bestHands.lo?.description()}")
                    }
                }
            } else {
                // Pre-flop: partial evaluation of hole cards only
                evaluator.highEvaluator.evaluatePartial(holeCards)?.description() ?: ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
