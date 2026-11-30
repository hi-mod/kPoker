package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Guards the house policy in [RoomPolicy].
 *
 * The betting limit and the poker variant are independent axes, so the engine
 * builds all nine pairs. This house does not spread No-Limit Omaha, a legal but
 * unusual game. These tests pin which pairs the house offers. A change to the
 * [RoomPolicy] map that widens or narrows the set fails a test on purpose.
 */
class RoomPolicyTest {

    @Test
    fun `texas holdem offers all three limits`() {
        assertEquals(
            setOf(LimitType.FIXED_LIMIT, LimitType.POT_LIMIT, LimitType.NO_LIMIT),
            RoomPolicy.allowedLimits(GameVariant.TEXAS_HOLDEM),
        )
    }

    @Test
    fun `omaha offers fixed limit and pot limit only`() {
        val expected = setOf(LimitType.FIXED_LIMIT, LimitType.POT_LIMIT)

        assertEquals(expected, RoomPolicy.allowedLimits(GameVariant.OMAHA))
        assertEquals(expected, RoomPolicy.allowedLimits(GameVariant.OMAHA_HI_LO))
    }

    @Test
    fun `no-limit omaha is not allowed`() {
        assertFalse(RoomPolicy.isAllowed(GameVariant.OMAHA, LimitType.NO_LIMIT))
        assertFalse(RoomPolicy.isAllowed(GameVariant.OMAHA_HI_LO, LimitType.NO_LIMIT))
    }

    @Test
    fun `pot limit omaha is allowed`() {
        assertTrue(RoomPolicy.isAllowed(GameVariant.OMAHA, LimitType.POT_LIMIT))
        assertTrue(RoomPolicy.isAllowed(GameVariant.OMAHA_HI_LO, LimitType.POT_LIMIT))
    }

    @Test
    fun `exactly the two omaha no-limit pairs are blocked`() {
        val blocked = GameVariant.entries.flatMap { variant ->
            LimitType.entries
                .filterNot { limitType -> RoomPolicy.isAllowed(variant, limitType) }
                .map { limitType -> variant to limitType }
        }.toSet()

        assertEquals(
            setOf(
                GameVariant.OMAHA to LimitType.NO_LIMIT,
                GameVariant.OMAHA_HI_LO to LimitType.NO_LIMIT,
            ),
            blocked,
            "The house must block exactly the two Omaha No-Limit pairs. If this set " +
                "changes, a policy edit widened or narrowed the offering.",
        )
    }
}
