package com.aaronchancey.poker.kpoker.betting

import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerState

/**
 * Calculates the permitted betting actions for a player and validates the actions that players send.
 *
 * The bet limits come from the [BettingRules] that [BettingStructure.limitType] selects: no-limit, pot-limit, or limit.
 *
 * @param structure the blinds, the ante, and the type of betting limit.
 */
class BettingManager(
    private val structure: BettingStructure,
    private val bettingRules: BettingRules = when (structure.limitType) {
        LimitType.POT_LIMIT -> PotLimitRules(structure)
        LimitType.NO_LIMIT -> NoLimitRules(structure)
        LimitType.FIXED_LIMIT -> LimitRules(structure)
    },
) {
    /**
     * Returns the permitted actions for [playerState] in the current betting round.
     *
     * The function offers ALL_IN only when the stack is more than the amount to call and
     * another player in the hand still has uncommitted chips to contest it.
     * The [BettingRules] must also offer it. Fixed-limit games offer only a short all-in.
     * If the stack covers only the call, the player uses CALL for the full stack.
     *
     * @param game the current game state. It supplies the players in the hand for the all-in rule.
     * @param playerState the player who acts.
     * @param currentBet the highest bet in the current round.
     * @param potSize the total pot. Pot-limit rules use it to calculate the maximum bet.
     * @param minRaise the minimum raise for the current round.
     * @return the permitted actions, the bet limits, and the amount to call. The amount to call is never more than the stack.
     */
    fun getValidActions(
        game: GameState,
        playerState: PlayerState,
        currentBet: ChipAmount,
        potSize: ChipAmount,
        minRaise: ChipAmount,
    ): ActionRequest {
        val betLimits = bettingRules.calculateBetLimits(playerState, currentBet, potSize, minRaise)

        val amountToCall = currentBet - playerState.currentBet

        val validActions = buildSet {
            // Always can fold (unless no bet to call)
            if (amountToCall > 0.0) {
                add(ActionType.FOLD)
            }

            // Check if no bet to call
            if (amountToCall == 0.0) {
                add(ActionType.CHECK)
            }

            // Call if there's a bet and player has chips
            if (amountToCall > 0 && playerState.chips > 0) {
                add(ActionType.CALL)
            }

            // Bet if no current bet
            if (currentBet == 0.0 && playerState.chips >= structure.minBet) {
                add(ActionType.BET)
            }

            // Raise if there's a bet and player has enough chips
            if (currentBet > 0 && playerState.chips >= currentBet + minRaise) {
                add(ActionType.RAISE)
            }

            // All-in is a raise. Offer it only when another player in the hand still has
            // uncommitted chips to contest it. A stack that only covers the call uses CALL.
            if (playerState.chips > amountToCall &&
                bettingRules.offersAllIn(playerState, betLimits) &&
                game.playersInHand.any { it.player.id != playerState.player.id && it.chips > 0 }
            ) {
                add(ActionType.ALL_IN)
            }
        }

        return ActionRequest(
            playerId = playerState.player.id,
            validActions = validActions,
            minimumDenomination = structure.minDenomination,
            minimumBet = betLimits.minBet,
            minimumRaise = minOf(minRaise, playerState.chips),
            maximumBet = minOf(betLimits.maxBet, playerState.chips + playerState.currentBet),
            amountToCall = minOf(amountToCall, playerState.chips),
            bettingType = structure.limitType,
        )
    }

    fun validateAction(
        action: Action,
        playerState: PlayerState,
        currentBet: ChipAmount,
        potSize: ChipAmount,
        minRaise: ChipAmount,
    ): Boolean {
        val betLimits = bettingRules.calculateBetLimits(playerState, currentBet, potSize, minRaise)

        return when (action) {
            is Action.Fold -> true

            is Action.Check -> currentBet == playerState.currentBet

            is Action.Call -> {
                val toCall = currentBet - playerState.currentBet
                val maxCall = minOf(toCall, playerState.chips)
                action.amount >= maxCall - CHIP_EPSILON && action.amount <= maxCall + CHIP_EPSILON
            }

            is Action.Bet -> {
                val isValidDenomination = isValidDenomination(action.amount)
                currentBet == 0.0 &&
                    bettingRules.validateBetAmount(action.amount, betLimits, isRaise = false) &&
                    isValidDenomination
            }

            is Action.Raise -> {
                val isValidDenomination = isValidDenomination(action.amount)
                action.amount >= minRaise - CHIP_EPSILON &&
                    action.totalBet >= currentBet + minRaise - CHIP_EPSILON &&
                    bettingRules.validateBetAmount(action.totalBet, betLimits, isRaise = true) &&
                    isValidDenomination
            }

            is Action.AllIn ->
                action.amount >= playerState.chips - CHIP_EPSILON &&
                    action.amount <= playerState.chips + CHIP_EPSILON &&
                    bettingRules.permitsAllIn(playerState, betLimits)

            is Action.PostBlind -> action.amount <= playerState.chips + CHIP_EPSILON

            // Showdown actions are validated by processShowdownAction, not here
            is Action.Show, is Action.Muck, is Action.Collect -> false
        }
    }

    private fun isValidDenomination(amount: ChipAmount): Boolean {
        val remainder = amount % structure.minDenomination
        return remainder < CHIP_EPSILON || remainder > structure.minDenomination - CHIP_EPSILON
    }
}
