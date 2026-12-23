package com.aaronchancey.poker.presentation.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class FloatingWindowStateTest {
    // A density of 1 makes pixels equal to dp and hides conversion errors.
    private val density = Density(2f)
    private val bounds = Size(width = 4000f, height = 3000f)
    private val minSize = DpSize(width = 800.dp, height = 600.dp)

    private fun state(position: Offset = Offset.Zero) = FloatingWindowState(
        initialPosition = position,
        titleBarHeight = 48.dp,
        minSize = minSize,
    )

    private fun positionAfterDrag(dragAmount: Offset) = state()
        .apply { drag(dragAmount, bounds, density) }
        .visiblePosition(bounds, density)

    private fun sizeAfterResize(
        dragAmounts: List<Offset>,
        position: Offset = Offset.Zero,
        area: Size = bounds,
    ) = state(position)
        .apply { dragAmounts.forEach { resize(it, area, density) } }
        .size

    @Test
    fun dragInsideBoundsMovesWindow() = assertEquals(Offset(100f, 200f), positionAfterDrag(Offset(100f, 200f)))

    @Test
    fun dragToNegativePositionStopsAtOrigin() = assertEquals(Offset.Zero, positionAfterDrag(Offset(-10f, -10f)))

    @Test
    fun titleBarStaysReachable() = assertEquals(Offset(3904f, 2904f), positionAfterDrag(Offset(5000f, 5000f)))

    @Test
    fun boundsSmallerThanTitleBarGiveOrigin() = assertEquals(
        Offset.Zero,
        state(Offset(10f, 10f)).visiblePosition(Size(20f, 20f), density),
    )

    @Test
    fun smallerBoundsMoveVisiblePosition() = assertEquals(
        Offset(904f, 704f),
        state(Offset(3000f, 2000f)).visiblePosition(Size(1000f, 800f), density),
    )

    @Test
    fun startSizeIsMinimumSize() = assertEquals(minSize, state().size)

    @Test
    fun resizeConvertsPixelsToDp() = assertEquals(DpSize(900.dp, 650.dp), sizeAfterResize(listOf(Offset(200f, 100f))))

    @Test
    fun resizeAddsEachDrag() = assertEquals(
        DpSize(850.dp, 625.dp),
        sizeAfterResize(listOf(Offset(200f, 100f), Offset(-100f, -50f))),
    )

    @Test
    fun inwardResizeStopsAtMinimumSize() = assertEquals(minSize, sizeAfterResize(listOf(Offset(-500f, -500f))))

    @Test
    fun outwardResizeStopsAtBounds() = assertEquals(
        DpSize(2000.dp, 1500.dp),
        sizeAfterResize(listOf(Offset(9999f, 9999f))),
    )

    @Test
    fun movedWindowHasLessSpaceToGrow() = assertEquals(
        DpSize(1500.dp, 1250.dp),
        sizeAfterResize(listOf(Offset(9999f, 9999f)), position = Offset(1000f, 500f)),
    )

    @Test
    fun boundsSmallerThanMinimumSizeKeepMinimumSize() = assertEquals(
        minSize,
        sizeAfterResize(listOf(Offset(100f, 100f)), area = Size(400f, 400f)),
    )

    @Test
    fun dragPastLimitWaitsForPointer() {
        val state = state().apply {
            startDrag(bounds, density)
            drag(Offset(-300f, -300f), bounds, density)
            drag(Offset(200f, 200f), bounds, density)
        }
        assertEquals(Offset.Zero, state.visiblePosition(bounds, density))

        state.drag(Offset(150f, 150f), bounds, density)
        assertEquals(Offset(50f, 50f), state.visiblePosition(bounds, density))
    }

    @Test
    fun newDragDiscardsOldExcess() {
        val state = state().apply {
            startDrag(bounds, density)
            drag(Offset(-300f, -300f), bounds, density)
            startDrag(bounds, density)
            drag(Offset(100f, 100f), bounds, density)
        }
        assertEquals(Offset(100f, 100f), state.visiblePosition(bounds, density))
    }

    @Test
    fun resizePastBoundsWaitsForPointer() {
        val state = state().apply {
            startResize(bounds, density)
            resize(Offset(2700f, 2100f), bounds, density)
            resize(Offset(-200f, -200f), bounds, density)
        }
        assertEquals(DpSize(2000.dp, 1500.dp), state.size)

        state.resize(Offset(-200f, -200f), bounds, density)
        assertEquals(DpSize(1950.dp, 1450.dp), state.size)
    }

    @Test
    fun resizePastMinimumWaitsForPointer() {
        val state = state().apply {
            startResize(bounds, density)
            resize(Offset(-300f, -300f), bounds, density)
            resize(Offset(200f, 200f), bounds, density)
        }
        assertEquals(minSize, state.size)

        state.resize(Offset(200f, 200f), bounds, density)
        assertEquals(DpSize(850.dp, 650.dp), state.size)
    }

    @Test
    fun newResizeDiscardsOldExcess() {
        val state = state().apply {
            startResize(bounds, density)
            resize(Offset(-300f, -300f), bounds, density)
            startResize(bounds, density)
            resize(Offset(100f, 100f), bounds, density)
        }
        assertEquals(DpSize(850.dp, 650.dp), state.size)
    }

    @Test
    fun resizeStartsFromVisibleSizeWhenBoundsShrink() {
        val smallerBounds = Size(width = 2000f, height = 1600f)
        val state = state().apply {
            startResize(bounds, density)
            resize(Offset(9999f, 9999f), bounds, density)
            startResize(smallerBounds, density)
            resize(Offset(-100f, -100f), smallerBounds, density)
        }
        assertEquals(DpSize(950.dp, 750.dp), state.size)
    }
}
