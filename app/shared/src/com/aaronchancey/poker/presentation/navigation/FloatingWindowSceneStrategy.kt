package com.aaronchancey.poker.presentation.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.get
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
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>) = entries
        .takeIf { it.isNotEmpty() && it.all { entry -> entry.metadata[WindowKey] != null } }
        ?.let(::FloatingWindowScene)
}

data class FloatingWindowScene(
    override val entries: List<NavEntry<NavKey>>,
) : Scene<NavKey> {
    override val key = "floating-windows"
    override val previousEntries = emptyList<NavEntry<NavKey>>()

    override val content: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            entries.forEachIndexed { index, entry ->
                key(entry.contentKey) {
                    entry.metadata[WindowKey]?.let { spec ->
                        FloatingWindow(spec = spec, cascadeIndex = index) { entry.Content() }
                    }
                }
            }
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
    val state = remember {
        val start = with(density) { (CascadeStep * cascadeIndex).toPx() }
        FloatingWindowState(
            initialPosition = Offset(start, start),
            titleBarHeight = TitleBarHeight,
            minSize = DpSize(WindowWidth, WindowHeight),
        )
    }

    val interactionSource = remember { MutableInteractionSource() }
    val currentOnFocus by rememberUpdatedState(spec.onFocus)
    Surface(
        modifier = Modifier
            .offset {
                val visible = state.visiblePosition(bounds = bounds, density = this)
                IntOffset(visible.x.roundToInt(), visible.y.roundToInt())
            }
            .size(width = min(state.size.width, maxWidth), height = min(state.size.height, maxHeight))
            .hoverable(interactionSource)
            .indication(interactionSource, ripple())
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    currentOnFocus()
                }
            },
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
                        detectDragGestures(
                            onDragStart = { state.startDrag(bounds = bounds, density = this) },
                        ) { change, dragAmount ->
                            change.consume()
                            state.drag(dragAmount = dragAmount, bounds = bounds, density = this)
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
                            detectDragGestures(
                                onDragStart = { state.startResize(bounds = bounds, density = this) },
                            ) { change, dragAmount ->
                                change.consume()
                                state.resize(dragAmount = dragAmount, bounds = bounds, density = this)
                            }
                        }
                        .scale(scaleX = -1f, scaleY = 1f),
                )
            }
        }
    }
}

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
