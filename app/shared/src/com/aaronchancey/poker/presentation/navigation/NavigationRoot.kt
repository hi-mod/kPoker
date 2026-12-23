package com.aaronchancey.poker.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.metadata
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.aaronchancey.poker.presentation.lobby.LobbyIntent
import com.aaronchancey.poker.presentation.lobby.LobbyScreen
import com.aaronchancey.poker.presentation.lobby.LobbyViewModel
import com.aaronchancey.poker.presentation.room.RoomScreen
import com.aaronchancey.poker.presentation.room.RoomViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun NavigationRoot(
    navigator: Navigator,
    sceneStrategies: SceneStrategy<NavKey> = SinglePaneSceneStrategy(),
    modifier: Modifier = Modifier,
) {
    val lobbyViewModel = koinViewModel<LobbyViewModel>()
    val lobbyState by lobbyViewModel.state.collectAsStateWithLifecycle()
    val closeRoom = { roomId: String -> lobbyViewModel.onIntent(LobbyIntent.CloseRoom(roomId)) }
    val backStack by navigator.backStack.collectAsStateWithLifecycle()
    NavDisplay(
        modifier = modifier,
        backStack = backStack,
        onBack = { (backStack.last() as? NavRoute.Room)?.let { closeRoom(it.roomId) } },
        sceneStrategies = listOf(sceneStrategies),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<NavRoute.Lobby>(
                metadata =
                    metadata {
                        put(
                            WindowKey,
                            WindowSpec(
                                title = "Lobby",
                                route = NavRoute.Lobby,
                                onFocus = { navigator.focus(NavRoute.Lobby) },
                            ),
                        )
                    },
            ) {
                LobbyScreen(state = lobbyState, onIntent = lobbyViewModel::onIntent)
            }
            entry<NavRoute.Room>(
                metadata = { room ->
                    metadata {
                        put(
                            WindowKey,
                            WindowSpec(
                                title = "Room ${room.roomId}",
                                route = room,
                                onFocus = { navigator.focus(room) },
                                onClose = { closeRoom(room.roomId) },
                            ),
                        )
                    }
                },
            ) { room ->
                val viewModel = koinViewModel<RoomViewModel>(
                    key = room.roomId,
                    parameters = { parametersOf(NavRoute.Room(room.roomId, room.playerName, room.playerId)) },
                )
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                RoomScreen(
                    uiState = uiState,
                    effects = viewModel.effects,
                    onDisconnected = { closeRoom(room.roomId) },
                    onIntent = viewModel::onIntent,
                )
            }
        },
    )
}
