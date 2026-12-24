package com.aaronchancey.poker.presentation.room.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    /** Space between objects on the table. */
    val spacing: Dp,
    /** Padding inside the player nameplate. */
    val nameplatePadding: Dp,
    /** Horizontal offset between fanned hole cards. */
    val holeCardOffset: Dp,
    /** Padding around the face of each chip. */
    val chipPadding: Dp,
    /** Vertical offset per stacked chip. */
    val chipStackOffset: Dp,
    /** Whether this is a mobile-sized viewport. */
    val isMobile: Boolean,
) {
    companion object {
        private val ReferenceWidth = 700.dp
        private val ReferenceHeight = 400.dp
        private val ReferenceCardHeight = 50.dp
        private val ReferenceChipSize = 35.dp
        private val ReferenceChipTextSize = 10.sp
        private val ReferenceChipStackOffset = 4.dp
        private val ReferenceTablePadding = 16.dp
        private val ReferenceSpacing = 8.dp
        private val ReferenceNameplatePadding = 4.dp
        private val ReferenceHoleCardOffset = 8.dp
        private val ReferenceChipPadding = 2.dp

        /** Rotation in degrees for each hole card in the fan layout. */
        const val HOLE_CARD_ROTATION = 10f

        /** Calculates sizes that change continuously with a table area of [width] by [height]. */
        fun forTable(width: Dp, height: Dp): TableScale {
            val factor = minOf(width / ReferenceWidth, height / ReferenceHeight)
            return TableScale(
                cardHeight = ReferenceCardHeight * factor,
                chipSize = ReferenceChipSize * factor,
                chipTextSize = ReferenceChipTextSize * factor,
                nameplateTextSize = (8f * factor).coerceAtLeast(10f).sp,
                tablePadding = ReferenceTablePadding * factor,
                spacing = ReferenceSpacing * factor,
                nameplatePadding = ReferenceNameplatePadding * factor,
                holeCardOffset = ReferenceHoleCardOffset * factor,
                chipPadding = ReferenceChipPadding * factor,
                chipStackOffset = ReferenceChipStackOffset * factor,
                isMobile = factor < 1f,
            )
        }
    }
}

/**
 * CompositionLocal providing the current [TableScale] to descendant composables.
 */
val LocalTableScale = compositionLocalOf { TableScale.forTable(width = 800.dp, height = 600.dp) }
