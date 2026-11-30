package com.aaronchancey.poker.kpoker.evaluation

import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.core.HandRank
import com.aaronchancey.poker.kpoker.core.Rank
import com.aaronchancey.poker.kpoker.game.GameVariant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Guards the Omaha "exactly 2 hole cards + 3 community cards" selection rule for
 * both high and low hands.
 *
 * A past bug built the low hand from `combinations(holeCards, 5)`. Omaha deals 4
 * hole cards, so that produced no combinations and the low hand never formed.
 * These tests fail if any evaluator stops enforcing 2+3.
 */
class OmahaSelectionRuleTest {

    private val omahaHandEvaluator = GameVariant.OMAHA_HI_LO.gameMetaData.handEvaluationRule.highEvaluator
    private val loHandEvaluator = GameVariant.OMAHA_HI_LO.gameMetaData.handEvaluationRule.loEvaluator!!

    private fun cards(vararg cardStrings: String): List<Card> = cardStrings.map { Card.fromString(it) }

    @Test
    fun `omaha low uses exactly two hole cards and three community cards`() {
        // Hole holds the only ace and the only deuce; the board holds 3, 4, 5.
        // The nut low A-2-3-4-5 can only form from 2 hole cards and 3 board cards.
        val hole = cards("As", "2h", "Kd", "Qc")
        val community = cards("3d", "4c", "5s", "Kh", "Qd")

        val result = loHandEvaluator.findBestHand(hole, community)

        assertNotNull(result, "Expected a high hand and a qualifying low hand")

        assertEquals(
            setOf(Rank.ACE, Rank.TWO, Rank.THREE, Rank.FOUR, Rank.FIVE),
            result.cards.map { it.rank }.toSet(),
            "Low hand should be the wheel A-2-3-4-5",
        )
        assertEquals(2, result.cards.count { it in hole }, "Low must use exactly 2 hole cards")
        assertEquals(3, result.cards.count { it in community }, "Low must use exactly 3 community cards")
    }

    @Test
    fun `omaha low is impossible when only one hole card qualifies`() {
        // The board alone makes a 6-low (2-3-4-5-6), but that uses 0 hole cards.
        // The hole has only one low card (the ace); the second hole card is always
        // higher than 8, so no 2+3 combination qualifies.
        val hole = cards("As", "Kh", "Qd", "Jc")
        val community = cards("2d", "3c", "4s", "5h", "6d")

        val result = loHandEvaluator.findBestHand(hole, community)

        assertNull(result, "No qualifying low: board-only low is illegal in Omaha")
    }

    @Test
    fun `omaha high needs two hole cards of a suit for a flush`() {
        // The board shows four spades, but the hole has only one spade. Omaha
        // forbids a flush here, because it needs exactly 2 hole cards of the suit.
        val hole = cards("As", "Kh", "7d", "2c")
        val community = cards("2s", "5s", "9s", "Js", "3h")

        val best = omahaHandEvaluator.findBestHand(hole, community)

        assertNotNull(best, "Expected a high hand and a qualifying low hand")
        assertNotEquals(HandRank.FLUSH, best.rank, "One hole spade cannot make a flush in Omaha")
        assertEquals(HandRank.ONE_PAIR, best.rank, "Best legal hand is a pair of deuces (2c + 2s)")
    }
}
