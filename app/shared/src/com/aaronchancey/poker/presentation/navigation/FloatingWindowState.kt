package com.aaronchancey.poker.presentation.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.min

/**
 * Holds the position and the size of a floating window.
 *
 * @param initialPosition Top left corner of the window at the start, in pixels.
 * @param titleBarHeight Height of the title bar. At least this much of the window stays in the bounds.
 * @property minSize Smallest size of the window. This is also the size at the start.
 */
@Stable
internal class FloatingWindowState(
    initialPosition: Offset,
    private val titleBarHeight: Dp,
    private val minSize: DpSize,
) {
    private var position by mutableStateOf(initialPosition)

    // The requested values have no limits. They keep the window aligned with the pointer after it passes a limit.
    private var requestedPosition = initialPosition
    private var requestedSize = minSize

    /** Size that the user selected. The layout can show a smaller window if the bounds are smaller. */
    var size by mutableStateOf(minSize)
        private set

    /**
     * Gives the top left corner of the window, clamped to [bounds].
     *
     * The bounds can become smaller after a drag, so the layout must use this value.
     *
     * @param bounds Size of the area that contains the window, in pixels.
     * @param density Density that converts the title bar height to pixels.
     */
    fun visiblePosition(bounds: Size, density: Density): Offset = clamp(position, bounds, density)

    /**
     * Starts a drag gesture from the position that the user sees.
     *
     * Call this function before the first [drag] of each gesture.
     *
     * @param bounds Size of the area that contains the window, in pixels.
     * @param density Density that converts the title bar height to pixels.
     */
    fun startDrag(bounds: Size, density: Density) {
        requestedPosition = visiblePosition(bounds, density)
    }

    /**
     * Moves the window by [dragAmount] pixels and keeps the title bar in [bounds].
     *
     * If the pointer passes a limit, the window stays there until the pointer comes back to that limit.
     *
     * @param dragAmount Distance of the drag, in pixels.
     * @param bounds Size of the area that contains the window, in pixels.
     * @param density Density that converts the title bar height to pixels.
     */
    fun drag(dragAmount: Offset, bounds: Size, density: Density) {
        requestedPosition += dragAmount
        position = clamp(requestedPosition, bounds, density)
    }

    /**
     * Starts a resize gesture from the size that the user sees.
     *
     * Call this function before the first [resize] of each gesture.
     *
     * @param bounds Size of the area that contains the window, in pixels.
     * @param density Density that converts pixels to [Dp].
     */
    fun startResize(bounds: Size, density: Density) {
        requestedSize = with(density) {
            DpSize(
                width = min(size.width, bounds.width.toDp()),
                height = min(size.height, bounds.height.toDp()),
            )
        }
    }

    /**
     * Changes the window size by [dragAmount] pixels.
     *
     * The window stops at the edge of [bounds], but it does not become smaller than [minSize].
     * If the pointer passes a limit, the size stays the same until the pointer comes back to that limit.
     *
     * @param dragAmount Distance of the drag, in pixels.
     * @param bounds Size of the area that contains the window, in pixels.
     * @param density Density that converts pixels to [Dp].
     */
    fun resize(dragAmount: Offset, bounds: Size, density: Density) {
        val visible = visiblePosition(bounds, density)
        requestedSize += with(density) { DpSize(width = dragAmount.x.toDp(), height = dragAmount.y.toDp()) }
        size = with(density) {
            val maxWidth = (bounds.width - visible.x).toDp().coerceAtLeast(minSize.width)
            val maxHeight = (bounds.height - visible.y).toDp().coerceAtLeast(minSize.height)
            DpSize(
                width = requestedSize.width.coerceIn(minSize.width, maxWidth),
                height = requestedSize.height.coerceIn(minSize.height, maxHeight),
            )
        }
    }

    private fun clamp(target: Offset, bounds: Size, density: Density): Offset {
        val titleBar = with(density) { titleBarHeight.toPx() }
        return Offset(
            x = target.x.coerceIn(0f, (bounds.width - titleBar).coerceAtLeast(0f)),
            y = target.y.coerceIn(0f, (bounds.height - titleBar).coerceAtLeast(0f)),
        )
    }
}
