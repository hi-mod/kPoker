package com.aaronchancey.poker

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeViewport
import com.aaronchancey.poker.di.appModule
import com.aaronchancey.poker.di.wasmModule
import com.aaronchancey.poker.presentation.navigation.FloatingWindowSceneStrategy
import kotlinx.browser.window
import org.koin.compose.KoinApplication
import org.koin.dsl.koinConfiguration

/**
 * Web entry point with URL-based routing.
 *
 * URL patterns:
 * - No params: Lobby mode
 * - ?roomId=xxx&playerName=yyy&playerId=zzz: Room mode
 *
 * Multi-window strategy:
 * - Lobby opens room in a popup window with URL params
 * - Lobby polls popup windows to detect when they close
 * - Room window also notifies lobby via postMessage (backup mechanism)
 */
fun main() {
    (val roomId, val playerName, val playerId) = parseUrlParams()

    // Diagnostic logging: URL params
    console.log("[Main] Parsed URL params: roomId=$roomId, playerName=$playerName, playerId=$playerId")
    console.log("[Main] Mode: ${if (roomId != null) "ROOM" else "LOBBY"}")

    ComposeViewport {
        KoinApplication(
            configuration = koinConfiguration(
                declaration = {
                    modules(appModule, wasmModule)
                },
            ),
            content = {
                val windows = remember { FloatingWindowSceneStrategy() }
                App(sceneStrategies = windows)
            },
        )
    }
}

/**
 * Parsed URL parameters for room routing.
 */
private data class UrlParams(
    val roomId: String?,
    val playerName: String?,
    val playerId: String?,
)

/**
 * Parses URL query parameters.
 */
private fun parseUrlParams(): UrlParams {
    val search = window.location.search
    if (search.isBlank() || search == "?") {
        return UrlParams(null, null, null)
    }

    val params = search.removePrefix("?")
        .split("&")
        .associate { param ->
            val parts = param.split("=", limit = 2)
            val key = decodeURIComponent(parts[0])
            val value = if (parts.size > 1) decodeURIComponent(parts[1]) else ""
            key to value
        }

    return UrlParams(
        roomId = params["roomId"]?.ifBlank { null },
        playerName = params["playerName"]?.ifBlank { null },
        playerId = params["playerId"]?.ifBlank { null },
    )
}

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(s) => decodeURIComponent(s)")
private external fun decodeURIComponent(s: String): String

// Console logging for diagnostics - must be lowercase to match JS's console object
@Suppress("ktlint:standard:class-naming", "ClassName")
private external object console {
    fun log(message: String)
}
