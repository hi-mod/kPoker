package com.aaronchancey.poker.presentation.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import com.aaronchancey.poker.presentation.common.icons.Icons
import kotlin.math.roundToInt

private val WindowWidth = 800.dp
private val WindowHeight = 600.dp
private val TitleBarHeight = 48.dp
private val CascadeStep = 32.dp

/** Shows each entry that has a [WindowSpec] as a window that the user can drag, above the other content. */
class FloatingWindowSceneStrategy : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? {
        val entry = entries.lastOrNull() ?: return null
        val spec = entry.metadata[WindowKey] ?: return null
        val below = entries.dropLast(1)
        // An overlay needs content under it, so the bottom entry is a usual scene.
        return if (below.isEmpty()) {
            RootWindowScene(entry.contentKey, entry, spec)
        } else {
            FloatingWindowScene(entry.contentKey, entry, below, spec)
        }
    }
}

private data class RootWindowScene(
    override val key: Any,
    private val entry: NavEntry<NavKey>,
    private val spec: WindowSpec,
) : Scene<NavKey> {
    override val entries = listOf(entry)
    override val previousEntries = emptyList<NavEntry<NavKey>>()

    override val content: @Composable () -> Unit = {
        FloatingWindow(spec = spec, cascadeIndex = 0) { entry.Content() }
    }
}

private data class FloatingWindowScene(
    override val key: Any,
    private val entry: NavEntry<NavKey>,
    override val previousEntries: List<NavEntry<NavKey>>,
    private val spec: WindowSpec,
) : OverlayScene<NavKey> {
    override val entries = listOf(entry)
    override val overlaidEntries = previousEntries

    override val content: @Composable () -> Unit = {
        val lifecycleOwner = rememberLifecycleOwner()
        FloatingWindow(spec = spec, cascadeIndex = previousEntries.size) {
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { entry.Content() }
        }
    }
}

@Composable
private fun FloatingWindow(
    spec: WindowSpec,
    cascadeIndex: Int,
    content: @Composable () -> Unit,
) = BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val bounds by rememberUpdatedState(Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
    val titleBar = with(density) { TitleBarHeight.toPx() }
    var windowSize by remember { mutableStateOf(DpSize(WindowWidth, WindowHeight)) }
    var position by remember {
        val start = with(density) { (CascadeStep * cascadeIndex).toPx() }
        mutableStateOf(Offset(start, start))
    }

    Surface(
        modifier = Modifier
            .offset {
                // Clamp here also, because the browser can become smaller after a drag.
                val visible = clampWindowPosition(position, bounds, titleBar)
                IntOffset(visible.x.roundToInt(), visible.y.roundToInt())
            }
            .size(width = min(windowSize.width, maxWidth), height = min(windowSize.height, maxHeight)),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 8.dp,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TitleBarHeight)
                    .background(MaterialTheme.colorScheme.primary)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            position = clampWindowPosition(position + dragAmount, bounds, titleBar)
                        }
                    }
                    .padding(start = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = spec.title,
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
                spec.onClose?.let {
                    IconButton(
                        onClick = spec.onClose,
                    ) {
                        Icon(
                            imageVector = Icons.close,
                            contentDescription = "close",
                        )
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                content()
                Icon(
                    imageVector = Icons.resize,
                    contentDescription = "resize",
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val visible = clampWindowPosition(position, bounds, titleBar)
                                val maxWidth = (bounds.width - visible.x).toDp().coerceAtLeast(WindowWidth)
                                val maxHeight = (bounds.height - visible.y).toDp().coerceAtLeast(WindowHeight)
                                windowSize = DpSize(
                                    width = (windowSize.width + dragAmount.x.toDp()).coerceIn(WindowWidth, maxWidth),
                                    height = (windowSize.height + dragAmount.y.toDp()).coerceIn(WindowHeight, maxHeight),
                                )
                            }
                        }
                        .scale(scaleX = -1f, scaleY = 1f),
                )
            }
        }
    }
}

/**
 * Keeps a window where the user can still drag it.
 *
 * @param position Top left corner that the user asked for, in pixels.
 * @param bounds Size of the area that contains the window.
 * @param titleBar Height of the title bar. At least this much of the window stays in [bounds].
 */
internal fun clampWindowPosition(position: Offset, bounds: Size, titleBar: Float): Offset = Offset(
    x = position.x.coerceIn(0f, (bounds.width - titleBar).coerceAtLeast(0f)),
    y = position.y.coerceIn(0f, (bounds.height - titleBar).coerceAtLeast(0f)),
)

@Preview
@Composable
private fun FloatingWindowPreview() = FloatingWindow(
    spec = WindowSpec(
        title = "Floating",
        route = NavRoute.Room("test", "test", "test"),
        onClose = {},
    ),
    cascadeIndex = 0,
) {
    Text("hello world")
}
