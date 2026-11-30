package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests for [PokerGame.addEventListener] and [PokerGame.removeEventListener].
 */
class EventListenerTest {

    private fun createGame() = gameFor(
        variant = GameVariant.TEXAS_HOLDEM,
        limitType = LimitType.NO_LIMIT,
        smallBlind = 1.0,
        bigBlind = 2.0,
        minDenomination = 1.0,
    ).apply {
        initialize(
            Table.create("t", "Test", 2)
                .sitPlayer(1, PlayerState(Player("p1", "P1"), chips = 100.0))
                .sitPlayer(2, PlayerState(Player("p2", "P2"), chips = 100.0)),
        )
    }

    @Test
    fun `a removed listener gets no more events`() {
        val game = createGame()
        val received = mutableListOf<GameEvent>()
        val listener: (GameEvent) -> Unit = { received.add(it) }

        game.addEventListener(listener)
        game.startHand()
        assertTrue(received.isNotEmpty(), "The listener must get events while it is registered")

        val countWhileRegistered = received.size
        game.removeEventListener(listener)

        // A fold ends the heads-up hand and emits more events. The removed listener must not get them.
        val actor = game.currentState.currentActor!!
        game.processAction(Action.Fold(actor.player.id))

        assertEquals(countWhileRegistered, received.size, "The removed listener must get no more events")
    }
}
