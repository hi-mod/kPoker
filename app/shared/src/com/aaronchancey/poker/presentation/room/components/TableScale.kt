package com.aaronchancey.poker.presentation.room.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp

/**
 * Scale-dependent sizes for responsive poker table layout.
 *
 * Provided via [LocalTableScale] and computed from available constraints in [PokerTableScene].
 * Components read these values instead of hardcoding dp/sp, allowing the entire table
 * to scale correctly across desktop and mobile viewports.
 */
data class TableScale(
    /** Actual height of the card. */
    val cardHeight: Dp,
    /** Diameter of individual poker chip circles. */
    val chipSize: Dp,
    /** Font size for chip value text. */
    val chipTextSize: TextUnit,
    /** Font size for player name/chips nameplate. */
    val nameplateTextSize: TextUnit,
    /** Padding around the table image. */
    val tablePadding: Dp,
    /** Minimum height of the bottom action bar. */
    val actionBarMinHeight: Dp,
    /** Width constraint for bet input field and slider. */
    val betInputWidth: Dp,
    /** Spacing between action buttons. */
    val buttonSpacing: Dp,
    /** Pixel offset between fanned hole cards. */
    val holeCardOffset: Int,
    /** Rotation degrees per hole card in fan layout. */
    val holeCardRotation: Float,
    /** Vertical offset per stacked chip. */
    val chipStackOffset: Dp,
    /** Whether this is a mobile-sized viewport. */
    val isMobile: Boolean,
) {
    companion object {
        private val ReferenceWidth = 700.dp
        private val ReferenceHeight = 400.dp
        private val ReferenceCardHeight = 50.dp
        private const val COMPACT_FACTOR = 0.5f

        /** Calculates sizes that change continuously with a table area of [width] by [height]. */
        fun forTable(width: Dp, height: Dp): TableScale {
            val factor = minOf(width / ReferenceWidth, height / ReferenceHeight)
            // 0 gives the compact sizes. 1 gives the full sizes.
            val t = ((factor - COMPACT_FACTOR) / (1f - COMPACT_FACTOR)).coerceIn(0f, 1f)
            return TableScale(
                cardHeight = ReferenceCardHeight * factor,
                chipSize = lerp(22.dp, 35.dp, t),
                chipTextSize = lerp(9.sp, 15.sp, t),
                nameplateTextSize = lerp(10.sp, 16.sp, t),
                tablePadding = lerp(8.dp, 16.dp, t),
                actionBarMinHeight = lerp(56.dp, 105.dp, t),
                betInputWidth = lerp(120.dp, 200.dp, t),
                buttonSpacing = lerp(4.dp, 8.dp, t),
                holeCardOffset = lerp(5, 8, t),
                holeCardRotation = lerp(8f, 10f, t),
                chipStackOffset = lerp(2.dp, 4.dp, t),
                isMobile = factor < 1f,
            )
        }
    }
}

/**
 * CompositionLocal providing the current [TableScale] to descendant composables.
 */
val LocalTableScale = compositionLocalOf { TableScale.forTable(width = 800.dp, height = 600.dp) }
