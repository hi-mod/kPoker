package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.Seat
import com.aaronchancey.poker.kpoker.player.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Tests the dealer button side effect of `startHand`.
 *
 * `advanceDealer` is private. These tests drive it through the public [PokerGame.startHand]
 * and read the result from [PokerGame.currentState]. The important case is the second hand.
 * The button must move to the next seat and clear [PlayerState.isDealer] on the previous
 * dealer. A brute-force loop clears the flag on every seat, so it hides a bug that clears
 * only the new dealer. A single-pass transform that touches only changed seats does not.
 * These tests pin that invariant.
 */
class DealerButtonTest {

    private fun createGame(seats: Int): PokerGame {
        val table = (1..seats).fold(Table.create("t", "Test", seats)) { acc, seat ->
            acc.sitPlayer(seat, PlayerState(Player("p$seat", "P$seat"), chips = 100.0))
        }
        return gameFor(
            variant = GameVariant.TEXAS_HOLDEM,
            limitType = LimitType.NO_LIMIT,
            smallBlind = 1.0,
            bigBlind = 2.0,
            minDenomination = 1.0,
        ).apply { initialize(table) }
    }

    /** The seats whose player holds the dealer flag. Exactly one seat must qualify. */
    private val PokerGame.dealerSeatNumbers: List<Int>
        get() = currentState.table.occupiedSeats.filter { it.playerState?.isDealer == true }.map { it.number }

    private fun Seat.isDealerFlag(): Boolean = playerState?.isDealer == true

    /** Folds the current actor until the hand completes. Fails if the hand does not end. */
    private fun PokerGame.foldToEnd() {
        repeat(MAX_ACTIONS) {
            if (!currentState.isHandInProgress) return
            val actor = currentState.currentActor ?: return
            processAction(Action.Fold(actor.player.id))
        }
        fail("Hand did not complete after $MAX_ACTIONS folds")
    }

    @Test
    fun `first hand marks exactly one dealer on the moved button seat`() {
        val game = createGame(seats = 3)

        game.startHand()

        // The initial dealerSeatNumber is 1. The first startHand moves the button one seat.
        assertEquals(2, game.currentState.dealerSeatNumber, "First hand must put the button on seat 2")
        assertEquals(listOf(2), game.dealerSeatNumbers, "Only seat 2 may hold the dealer flag")
    }

    @Test
    fun `second hand moves the button and clears the previous dealer flag`() {
        val game = createGame(seats = 3)

        game.startHand()
        assertEquals(2, game.currentState.dealerSeatNumber)
        game.foldToEnd()

        game.startHand()

        assertEquals(3, game.currentState.dealerSeatNumber, "Second hand must move the button to seat 3")
        assertEquals(listOf(3), game.dealerSeatNumbers, "Only the new dealer may hold the flag")

        val previousDealer = game.currentState.table.getSeat(2)
        assertEquals(false, previousDealer?.isDealerFlag(), "Seat 2 must lose the dealer flag")
    }

    private companion object {
        const val MAX_ACTIONS = 20
    }
}
