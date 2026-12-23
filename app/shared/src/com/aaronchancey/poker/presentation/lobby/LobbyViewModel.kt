package com.aaronchancey.poker.presentation.lobby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aaronchancey.poker.domain.onSuccess
import com.aaronchancey.poker.network.RoomClient
import com.aaronchancey.poker.presentation.navigation.NavRoute
import com.aaronchancey.poker.presentation.navigation.Navigator
import com.aaronchancey.poker.presentation.util.SettingKeys
import com.russhwolf.settings.Settings
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the lobby screen.
 *
 * Manages:
 * - Room list fetching
 * - Saved session restoration on app launch
 * - Room window opening requests
 */
class LobbyViewModel(
    private val settings: Settings,
    private val roomClient: RoomClient,
    private val navigator: Navigator,
) : ViewModel() {

    private val _state = MutableStateFlow(LobbyState())
    val state = _state
        .asStateFlow()
        .onStart { fetchSavedSettings() }
        .onStart { fetchRooms() }
        .onStart { checkSavedRoom() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LobbyState())

    private fun fetchSavedSettings() {
        _state.update { it.copy(playerName = settings.getString(SettingKeys.KEY_PLAYER_NAME, "")) }
    }

    fun onIntent(intent: LobbyIntent) = when (intent) {
        is LobbyIntent.JoinRoom -> handleJoinRoom(intent)
        is LobbyIntent.CloseRoom -> handleCloseRoom(intent.roomId)
        is LobbyIntent.ClearSavedRoom -> clearSavedRoom()
        is LobbyIntent.RefreshRooms -> refreshRooms()
    }

    private fun fetchRooms() = viewModelScope.launch {
        _state.update { it.copy(isLoading = true) }
        roomClient.getRooms()
            .onSuccess { rooms ->
                _state.update { it.copy(rooms = rooms) }
            }
        _state.update { it.copy(isLoading = false) }
    }

    private fun refreshRooms() {
        fetchRooms()
    }

    /**
     * Checks if there's a saved room session and opens it automatically.
     * Called on app launch via onStart.
     */
    private fun checkSavedRoom() {
        val savedRoomId = settings.getStringOrNull(SettingKeys.KEY_CURRENT_ROOM_ID)
        println("[LobbyViewModel] checkSavedRoom: savedRoomId=$savedRoomId")

        if (savedRoomId == null) {
            println("[LobbyViewModel] checkSavedRoom: No saved room found, skipping auto-rejoin")
            return
        }

        val savedRoomName = settings.getString(SettingKeys.KEY_CURRENT_ROOM_NAME, "")
        val savedPlayerName = settings.getString(SettingKeys.KEY_PLAYER_NAME, "")
        val existingPlayerId = settings.getStringOrNull(SettingKeys.KEY_PLAYER_ID)
        val playerId = existingPlayerId ?: Uuid.generateV4().toString()

        println("[LobbyViewModel] checkSavedRoom: Found saved session - roomName=$savedRoomName, playerName=$savedPlayerName, existingPlayerId=$existingPlayerId, usingPlayerId=$playerId")

        navigator.open(
            NavRoute.Room(
                roomId = savedRoomId,
                playerName = savedPlayerName,
                playerId = playerId,
            ),
        )
        println("[LobbyViewModel] checkSavedRoom: Added request to openRooms")
    }

    /**
     * Handles joining a room from the lobby UI.
     * Adds the room to openRooms state, which the platform layer renders as a window.
     */
    private fun handleJoinRoom(intent: LobbyIntent.JoinRoom) {
        println("[LobbyViewModel] handleJoinRoom: roomId=${intent.roomId}, roomName=${intent.roomName}, playerName=${intent.playerName}")

        val existingPlayerId = settings.getStringOrNull(SettingKeys.KEY_PLAYER_ID)
        val playerId = existingPlayerId ?: Uuid.generateV4().toString()

        println("[LobbyViewModel] handleJoinRoom: existingPlayerId=$existingPlayerId, usingPlayerId=$playerId")

        // Save player name for convenience
        settings.putString(SettingKeys.KEY_PLAYER_NAME, intent.playerName)

        navigator.open(
            NavRoute.Room(
                roomId = intent.roomId,
                playerName = intent.playerName,
                playerId = playerId,
            ),
        )
        println("[LobbyViewModel] handleJoinRoom: Added request to openRooms, count=${navigator.backStack.value.filterIsInstance<NavRoute.Room>().size}")
    }

    /**
     * Handles closing a room window.
     * Removes the room from openRooms state.
     */
    private fun handleCloseRoom(roomId: String) {
        println("[LobbyViewModel] handleCloseRoom: roomId=$roomId, openRooms before=${navigator.backStack.value.filterIsInstance<NavRoute.Room>().map { it.roomId }}")
        settings.remove(SettingKeys.KEY_CURRENT_ROOM_ID)
        settings.remove(SettingKeys.KEY_CURRENT_ROOM_NAME)
        navigator.close(roomId)
        println("[LobbyViewModel] handleCloseRoom: Removed room, openRooms after=${navigator.backStack.value.filterIsInstance<NavRoute.Room>().map { it.roomId }}")
    }

    /**
     * Clears the saved room session.
     */
    private fun clearSavedRoom() {
        settings.remove(SettingKeys.KEY_CURRENT_ROOM_ID)
        settings.remove(SettingKeys.KEY_CURRENT_ROOM_NAME)
    }
}
