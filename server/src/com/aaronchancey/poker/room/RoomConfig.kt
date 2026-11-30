package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.player.ChipAmount

/**
 * Configuration for a server room.
 */
data class RoomConfig(
    val roomId: String,
    val roomName: String,
    val maxPlayers: Int = 9,
    val smallBlind: ChipAmount = 1.0,
    val bigBlind: ChipAmount = 2.0,
    val ante: ChipAmount = 1.0,
    val minBuyIn: ChipAmount = 40.0,
    val maxBuyIn: ChipAmount = 200.0,
    val minDenomination: ChipAmount = 0.1,
    val variant: GameVariant,
    val limitType: LimitType,
    val maxRaises: Int? = null,
    val rakePercent: Double = 0.10,
    val rakeCap: ChipAmount = 6.0,
    val maxSpectators: Int = 100,
    val allowSpectators: Boolean = true,
    val reservationDurationMs: Long = 60_000,
)
