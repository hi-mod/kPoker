package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant

object RoomPolicy {
    private val allowedLimits: Map<GameVariant, Set<LimitType>> = mapOf(
        GameVariant.TEXAS_HOLDEM to setOf(LimitType.FIXED_LIMIT, LimitType.POT_LIMIT, LimitType.NO_LIMIT),
        GameVariant.OMAHA to setOf(LimitType.FIXED_LIMIT, LimitType.POT_LIMIT),
        GameVariant.OMAHA_HI_LO to setOf(LimitType.FIXED_LIMIT, LimitType.POT_LIMIT),
    )

    /** The limits this house offers for [variant]. Unlisted variants get all limits. */
    fun allowedLimits(variant: GameVariant): Set<LimitType> = allowedLimits[variant] ?: LimitType.entries.toSet()

    fun isAllowed(variant: GameVariant, limitType: LimitType): Boolean = limitType in allowedLimits(variant)
}
