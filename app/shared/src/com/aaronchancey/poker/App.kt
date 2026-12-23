package com.aaronchancey.poker

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import com.aaronchancey.poker.presentation.navigation.NavigationRoot
import org.koin.compose.koinInject

/**
 * Single-window App composable for platforms like Android.
 *
 * Uses internal navigation state to switch between Lobby and Room screens.
 * RoomViewModel is created with RoomParams when a room is selected.
 */
@Composable
fun App(
    sceneStrategies: SceneStrategy<NavKey> = SinglePaneSceneStrategy(),
) = MaterialExpressiveTheme {
    NavigationRoot(
        navigator = koinInject(),
        sceneStrategies = sceneStrategies,
    )
}
