package com.aaronchancey.poker.presentation.lobby

import com.aaronchancey.poker.shared.message.RoomInfo

data class LobbyState(
    val isLoading: Boolean = false,
    val playerName: String = "",
    val rooms: List<RoomInfo> = emptyList(),
)
