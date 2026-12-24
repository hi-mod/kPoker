package com.aaronchancey.poker.kpoker.betting

import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerState

/**
 * Betting rules for Fixed-Limit games.
 *
 * In limit poker, bets and raises are fixed amounts - players have no sizing freedom.
 * The bet size is typically the big blind on early streets and 2x big blind on later streets.
 * Players must bet exactly the fixed amount (or go all-in if short-stacked).
 */
class LimitRules(private val structure: BettingStructure) : BettingRules {

    override fun calculateBetLimits(
        playerState: PlayerState,
        currentBet: ChipAmount,
        potSize: ChipAmount,
        minRaise: ChipAmount,
    ): BetLimits {
        val fixedBetSize = structure.minBet
        return BetLimits(
            minBet = if (currentBet > 0.0) currentBet else fixedBetSize,
            maxBet = currentBet + fixedBetSize, // The only legal total for a bet or a raise
            minRaise = fixedBetSize,
        )
    }

    override fun validateBetAmount(
        amount: ChipAmount,
        limits: BetLimits,
        isRaise: Boolean,
    ): Boolean {
        // A bet or a raise must be exactly one fixed bet more than the current bet.
        // The only exception is a short all-in. See permitsAllIn.
        return kotlin.math.abs(amount - limits.maxBet) < CHIP_EPSILON
    }

    /** Permits an all-in only when the stack does not go above the fixed bet. */
    override fun permitsAllIn(
        playerState: PlayerState,
        limits: BetLimits,
    ): Boolean = playerState.currentBet + playerState.chips <= limits.maxBet + CHIP_EPSILON
}
