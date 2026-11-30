package com.aaronchancey.poker.kpoker.betting

import com.aaronchancey.poker.kpoker.player.ChipAmount
import kotlinx.serialization.Serializable

@Serializable
data class BettingStructure(
    val limitType: LimitType,
    val smallBlind: ChipAmount,
    val bigBlind: ChipAmount,
    val ante: ChipAmount? = null,
    val bringIn: ChipAmount = 0.0,
    val minBet: ChipAmount = bigBlind,
    val maxBet: ChipAmount? = null, // null = no limit
    val maxRaises: Int? = null, // null = unlimited
    val minDenomination: ChipAmount = 1.0,
) {
    companion object {
        /**
         * Builds the [BettingStructure] for one [LimitType]. This axis is
         * independent of the poker variant, so the same limit applies to any
         * game.
         *
         * @param limitType The betting limit.
         * @param smallBlind The small blind amount.
         * @param bigBlind The big blind amount.
         * @param ante The ante amount, or `null` for no ante.
         * @param minDenomination The smallest chip amount.
         * @param maxRaises The maximum number of raises in a round, or `null`
         *   for unlimited.
         * @return The betting structure for the limit type.
         */
        fun bettingStructureFor(
            limitType: LimitType,
            smallBlind: ChipAmount,
            bigBlind: ChipAmount,
            ante: ChipAmount?,
            minDenomination: ChipAmount,
            maxRaises: Int?,
        ) = when (limitType) {
            LimitType.FIXED_LIMIT -> fixedLimit(smallBlind, bigBlind, ante, maxRaises, minDenomination)
            LimitType.POT_LIMIT -> potLimit(smallBlind, bigBlind, ante, minDenomination)
            LimitType.NO_LIMIT -> noLimit(smallBlind, bigBlind, ante, minDenomination)
        }

        fun noLimit(
            smallBlind: ChipAmount,
            bigBlind: ChipAmount,
            ante: ChipAmount? = null,
            minDenomination: ChipAmount = 1.0,
        ) = BettingStructure(
            limitType = LimitType.NO_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        )

        fun potLimit(
            smallBlind: ChipAmount,
            bigBlind: ChipAmount,
            ante: ChipAmount? = null,
            minDenomination: ChipAmount = 1.0,
        ) = BettingStructure(
            limitType = LimitType.POT_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ) // Pot limit enforced in game logic

        fun fixedLimit(
            smallBlind: ChipAmount,
            bigBlind: ChipAmount,
            ante: ChipAmount? = null,
            maxRaises: Int? = 4,
            minDenomination: ChipAmount = 1.0,
        ) = BettingStructure(
            limitType = LimitType.FIXED_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            ante = ante,
            minBet = bigBlind,
            maxBet = bigBlind,
            maxRaises = maxRaises,
            minDenomination = minDenomination,
        )
    }
}
