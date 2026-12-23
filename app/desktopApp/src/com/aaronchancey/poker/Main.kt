package com.aaronchancey.poker

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.aaronchancey.poker.di.appModule
import com.aaronchancey.poker.di.jvmModule
import com.aaronchancey.poker.presentation.navigation.WindowSceneStrategy
import org.koin.compose.KoinApplication
import org.koin.dsl.koinConfiguration

/**
 * Desktop entry point with multi-window architecture.
 *
 * - Lobby window is always open
 * - Room window opens when joining a room
 * - Room window closes when disconnecting
 */
fun main() = application {
    KoinApplication(
        configuration = koinConfiguration(
            declaration = {
                modules(appModule, jvmModule)
            },
        ),
        content = {
            val lobbyWindowState = rememberWindowState()
            Window(
                onCloseRequest = ::exitApplication,
                state = lobbyWindowState,
                title = "Poker Lobby",
            ) {
                App(sceneStrategies = WindowSceneStrategy())
            }
        },
    )
}
