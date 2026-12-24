package com.aaronchancey.poker.presentation.room.components

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sizes of the controls around the poker table.
 *
 * These sizes do not follow the table scale. Controls need stable touch targets, and the action bar
 * takes its height from the table. A bar that followed the table would cause a layout loop.
 */
data class ControlSizes(
    /** Minimum height of the bottom action bar. */
    val actionBarMinHeight: Dp,
    /** Width of the bet input field and the slider. */
    val betInputWidth: Dp,
    /** Space between action buttons. */
    val buttonSpacing: Dp,
    /** Selects the compact layout and the short labels. */
    val isCompact: Boolean,
) {
    companion object {
        /** Sizes for a desktop window or a tablet. */
        val Full = ControlSizes(
            actionBarMinHeight = 105.dp,
            betInputWidth = 200.dp,
            buttonSpacing = 8.dp,
            isCompact = false,
        )

        /** Sizes for a phone. */
        val Compact = ControlSizes(
            actionBarMinHeight = 56.dp,
            betInputWidth = 120.dp,
            buttonSpacing = 4.dp,
            isCompact = true,
        )

        /** Selects the sizes for a room area of [width] by [height]. */
        fun forRoom(width: Dp, height: Dp): ControlSizes = if (width < 700.dp || height < 400.dp) Compact else Full
    }
}

/** Supplies the [ControlSizes] of the current room. */
val LocalControlSizes = staticCompositionLocalOf { ControlSizes.Full }
