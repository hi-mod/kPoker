package com.aaronchancey.poker.kpoker.history

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.BlindType
import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GamePhase
import com.aaronchancey.poker.kpoker.game.Winner
import com.aaronchancey.poker.kpoker.history.Recorder.handHistories
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

/**
 * Tests for [Recorder.recordHand] and [Recorder.handHistories].
 */
class RecorderTest {

    private val p1 = "p1"
    private val p2 = "p2"

    private fun cards(vararg symbols: String) = symbols.map { Card.fromString(it) }

    /**
     * Builds the events of one complete heads-up hand.
     *
     * The caller supplies the hand number so that a test can chain several hands.
     */
    private fun oneHand(handNumber: Long): List<GameEvent> {
        var clock = handNumber * 1000L
        fun ts() = clock++

        return listOf(
            GameEvent.HandStarted(handNumber = handNumber, dealerSeat = 0, timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.POSTING_BLINDS, timestamp = ts()),
            GameEvent.BlindPosted(playerId = p1, amount = 1.0, blindType = BlindType.SMALL_BLIND, timestamp = ts()),
            GameEvent.BlindPosted(playerId = p2, amount = 2.0, blindType = BlindType.BIG_BLIND, timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.DEALING, timestamp = ts()),
            GameEvent.HoleCardsDealt(playerId = p1, cards = cards("As", "Ks"), timestamp = ts()),
            GameEvent.HoleCardsDealt(playerId = p2, cards = cards("Qh", "Qd"), timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.PRE_FLOP, timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Call(playerId = p1, amount = 1.0), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p2), timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.FLOP, timestamp = ts()),
            GameEvent.CommunityCardsDealt(cards = cards("2c", "7d", "9h"), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p1), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Bet(playerId = p2, amount = 2.0), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Call(playerId = p1, amount = 2.0), timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.TURN, timestamp = ts()),
            GameEvent.CommunityCardsDealt(cards = cards("Jc"), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p1), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p2), timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.RIVER, timestamp = ts()),
            GameEvent.CommunityCardsDealt(cards = cards("3s"), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p1), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Check(playerId = p2), timestamp = ts()),
            GameEvent.PhaseChanged(phase = GamePhase.SHOWDOWN, timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Show(playerId = p1), timestamp = ts()),
            GameEvent.ActionTaken(action = Action.Muck(playerId = p2), timestamp = ts()),
            GameEvent.HandComplete(
                winners = listOf(Winner(playerId = p1, amount = 10.0, handDescription = "Ace high")),
                timestamp = ts(),
            ),
        )
    }

    @Test
    fun `recordHand throws when the events have no HandStarted`() {
        val events = listOf(
            GameEvent.PhaseChanged(phase = GamePhase.PRE_FLOP, timestamp = 1),
            GameEvent.HandComplete(winners = emptyList(), timestamp = 2),
        )

        assertFailsWith<IllegalStateException> { Recorder.recordHand(events) }
    }

    @Test
    fun `recordHand captures the hand metadata from HandStarted`() {
        (val handNumber, val playedAt, val dealerSeat) = Recorder.recordHand(oneHand(handNumber = 7))

        assertEquals(7L, handNumber)
        assertEquals(0, dealerSeat)
        assertEquals(7L * 1000L, playedAt, "playedAt must come from the HandStarted timestamp")
    }

    @Test
    fun `recordHand collects the forced bets from the blind events`() {
        val history = Recorder.recordHand(oneHand(handNumber = 1))

        assertEquals(
            listOf(
                Action.PostBlind(playerId = p1, amount = 1.0, blindType = BlindType.SMALL_BLIND),
                Action.PostBlind(playerId = p2, amount = 2.0, blindType = BlindType.BIG_BLIND),
            ),
            history.forcedBets,
        )
    }

    @Test
    fun `recordHand groups the actions into streets`() {
        val history = Recorder.recordHand(oneHand(handNumber = 1))

        assertContentEquals(
            listOf(GamePhase.PRE_FLOP, GamePhase.FLOP, GamePhase.TURN, GamePhase.RIVER, GamePhase.SHOWDOWN),
            history.streets.map { it.phase },
        )

        val preFlop = history.streets.first { it.phase == GamePhase.PRE_FLOP }
        assertEquals(
            listOf(Action.Call(playerId = p1, amount = 1.0), Action.Check(playerId = p2)),
            preFlop.actions,
        )

        val flop = history.streets.first { it.phase == GamePhase.FLOP }
        assertEquals(
            listOf(
                Action.Check(playerId = p1),
                Action.Bet(playerId = p2, amount = 2.0),
                Action.Call(playerId = p1, amount = 2.0),
            ),
            flop.actions,
        )
    }

    @Test
    fun `recordHand attaches the community cards to the street that dealt them`() {
        val history = Recorder.recordHand(oneHand(handNumber = 1))

        fun community(phase: GamePhase) = history.streets.first { it.phase == phase }.communityCards

        assertEquals(cards("2c", "7d", "9h"), community(GamePhase.FLOP))
        assertEquals(cards("Jc"), community(GamePhase.TURN))
        assertEquals(cards("3s"), community(GamePhase.RIVER))
        assertTrue(community(GamePhase.PRE_FLOP).isEmpty(), "Pre-flop deals no community cards")
    }

    @Test
    fun `recordHand records shown cards only for a player who shows`() {
        val history = Recorder.recordHand(oneHand(handNumber = 1))

        assertEquals(mapOf(p1 to cards("As", "Ks")), history.shownCards)
        assertTrue(p2 !in history.shownCards, "A player who mucks must not appear in shownCards")
    }

    @Test
    fun `recordHand collects the winners from HandComplete`() {
        val history = Recorder.recordHand(oneHand(handNumber = 1))

        assertEquals(
            listOf(Winner(playerId = p1, amount = 10.0, handDescription = "Ace high")),
            history.winners,
        )
    }

    @Test
    fun `handHistories emits one history for a single completed hand`() = runTest {
        val histories = oneHand(handNumber = 1).asFlow().handHistories().toList()

        assertEquals(1, histories.size)
        assertEquals(1L, histories.single().handNumber)
    }

    @Test
    fun `handHistories ignores events that arrive before the first HandStarted`() = runTest {
        val stray = listOf(
            GameEvent.ChatMessage(playerId = p1, message = "hi", timestamp = 1),
            GameEvent.PhaseChanged(phase = GamePhase.WAITING, timestamp = 2),
        )
        val events = stray + oneHand(handNumber = 1)

        val histories = events.asFlow().handHistories().toList()

        assertEquals(1, histories.size)
        assertEquals(1L, histories.single().handNumber)
    }

    @Test
    fun `handHistories emits one history per hand across several hands`() = runTest {
        val events = buildList {
            addAll(this@RecorderTest.oneHand(handNumber = 1))
            addAll(this@RecorderTest.oneHand(handNumber = 2))
            addAll(this@RecorderTest.oneHand(handNumber = 3))
        }

        val histories = events.asFlow().handHistories().toList()

        assertContentEquals(listOf(1L, 2L, 3L), histories.map { it.handNumber })
    }
}
