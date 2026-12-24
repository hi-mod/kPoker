package com.aaronchancey.poker.presentation.room

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaronchancey.poker.presentation.room.components.ControlSizes
import com.aaronchancey.poker.presentation.room.components.TableScale
import kotlin.test.Test
import kotlin.test.assertEquals

class TableScaleTest {
    private val reference = TableScale.forTable(width = 700.dp, height = 400.dp)

    @Test
    fun tableObjectsKeepTheSameProportionsAtAllSizes() = listOf(0.4f, 0.99f, 1.01f, 3f).forEach { factor ->
        val scale = TableScale.forTable(width = 700.dp * factor, height = 400.dp * factor)
        listOf(
            scale.cardHeight / reference.cardHeight,
            scale.chipSize / reference.chipSize,
            scale.chipTextSize.value / reference.chipTextSize.value,
            scale.chipStackOffset / reference.chipStackOffset,
            scale.chipPadding / reference.chipPadding,
            scale.holeCardOffset / reference.holeCardOffset,
            scale.spacing / reference.spacing,
            scale.nameplatePadding / reference.nameplatePadding,
            scale.tablePadding / reference.tablePadding,
        ).forEach { ratio -> assertEquals(expected = factor, actual = ratio, absoluteTolerance = 0.001f) }
    }

    @Test
    fun narrowTableUsesTheWidth() = assertEquals(25f, TableScale.forTable(width = 350.dp, height = 800.dp).cardHeight.value, 0.001f)

    @Test
    fun shortTableUsesTheHeight() = assertEquals(25f, TableScale.forTable(width = 1400.dp, height = 200.dp).cardHeight.value, 0.001f)

    @Test
    fun nameplateTextStaysReadableOnASmallTable() = assertEquals(10.sp, TableScale.forTable(width = 70.dp, height = 40.dp).nameplateTextSize)

    @Test
    fun controlsAreCompactBelowEitherLimit() {
        assertEquals(ControlSizes.Full, ControlSizes.forRoom(width = 700.dp, height = 400.dp))
        assertEquals(ControlSizes.Compact, ControlSizes.forRoom(width = 699.dp, height = 400.dp))
        assertEquals(ControlSizes.Compact, ControlSizes.forRoom(width = 700.dp, height = 399.dp))
    }
}
