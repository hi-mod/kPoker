package com.aaronchancey.poker.kpoker.betting

import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerState

/**
 * Betting rules for Pot-Limit games.
 *
 * In pot-limit poker, the maximum bet is the size of the pot (including the call amount).
 * The maximum total bet for a raise is the current bet plus the pot after the call.
 */
class PotLimitRules(private val structure: BettingStructure) : BettingRules {

    override fun calculateBetLimits(
        playerState: PlayerState,
        currentBet: ChipAmount,
        potSize: ChipAmount,
        minRaise: ChipAmount,
    ): BetLimits = BetLimits(
        minBet = if (currentBet > 0.0) currentBet else structure.minBet,
        maxBet = minOf(
            playerState.chips + playerState.currentBet,
            potSize + (currentBet * 2) - playerState.currentBet,
        ),
        minRaise = currentBet + minRaise,
    )

    override fun validateBetAmount(
        amount: ChipAmount,
        limits: BetLimits,
        isRaise: Boolean,
    ): Boolean = isAmountInRange(amount, limits)

    /** Always offers ALL_IN. For a deep stack, [ActionRequest.createAction] converts it to a pot bet. */
    override fun offersAllIn(playerState: PlayerState, limits: BetLimits): Boolean = true

    /** Permits an all-in only when the total bet does not go above the pot limit. */
    override fun permitsAllIn(
        playerState: PlayerState,
        limits: BetLimits,
    ): Boolean = playerState.currentBet + playerState.chips <= limits.maxBet + CHIP_EPSILON
}
