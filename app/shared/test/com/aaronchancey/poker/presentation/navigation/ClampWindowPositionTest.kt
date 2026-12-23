package com.aaronchancey.poker.presentation.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals

class ClampWindowPositionTest {
    private val bounds = Size(width = 1000f, height = 800f)

    private fun clamp(x: Float, y: Float, area: Size = bounds) = clampWindowPosition(position = Offset(x, y), bounds = area, titleBar = 48f)

    @Test
    fun positionInsideBoundsStays() = assertEquals(Offset(100f, 200f), clamp(100f, 200f))

    @Test
    fun negativePositionMovesToOrigin() = assertEquals(Offset.Zero, clamp(-10f, -10f))

    @Test
    fun titleBarStaysReachable() = assertEquals(Offset(952f, 752f), clamp(5000f, 5000f))

    @Test
    fun boundsSmallerThanTitleBarGiveOrigin() = assertEquals(Offset.Zero, clamp(10f, 10f, Size(20f, 20f)))
}
