package com.aaronchancey.poker.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.v2.Window
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

private data class WindowScene(
    override val key: Any,
    private val entry: NavEntry<NavKey>,
    override val previousEntries: List<NavEntry<NavKey>>,
    private val spec: WindowSpec,
) : OverlayScene<NavKey> {
    override val entries = listOf(entry)
    override val overlaidEntries = previousEntries

    @OptIn(ExperimentalComposeUiApi::class)
    override val content: @Composable () -> Unit = {
        val lifecycleOwner = rememberLifecycleOwner()
        Window(
            onCloseRequest = { spec.onClose?.invoke() },
            title = spec.title,
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { entry.Content() }
        }
    }
}

class WindowSceneStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? {
        val entry = entries.lastOrNull() ?: return null
        val spec = entry.metadata[WindowKey] ?: return null
        return if (entries.size == 1) null else WindowScene(entry.contentKey, entry, entries.dropLast(1), spec)
    }
}
