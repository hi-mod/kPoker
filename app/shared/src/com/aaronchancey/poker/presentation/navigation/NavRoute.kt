package com.aaronchancey.poker.presentation.navigation

import androidx.navigation3.runtime.NavKey
import com.aaronchancey.poker.kpoker.player.PlayerId
import kotlinx.serialization.Serializable

sealed interface NavRoute {
    @Serializable
    data object Lobby : NavRoute, NavKey

    @Serializable
    data class Room(
        val roomId: String,
        val playerName: String,
        val playerId: PlayerId,
    ) : NavRoute,
        NavKey
}
