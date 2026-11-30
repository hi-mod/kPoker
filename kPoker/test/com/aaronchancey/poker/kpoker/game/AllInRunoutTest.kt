package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.ActionType
import com.aaronchancey.poker.kpoker.betting.BettingManager
import com.aaronchancey.poker.kpoker.betting.BettingStructure
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.PlayerStatus
import com.aaronchancey.poker.kpoker.player.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Tests for the turn order when one or more players are all-in.
 *
 * The first hand of a new game puts the dealer on seat 2, because the initial
 * `dealerSeatNumber` is 1 and `startHand` moves it one seat. The tests use this
 * to know which seat acts first. `createGame` asserts the dealer seat, so a
 * change to the dealer logic gives a clear failure.
 */
class AllInRunoutTest {

    private fun createGame(vararg stacks: Double): PokerGame {
        val table = stacks.foldIndexed(Table.create("t", "Test", stacks.size)) { index, table, chips ->
            val seat = index + 1
            table.sitPlayer(seat, PlayerState(Player("p$seat", "P$seat"), chips = chips))
        }
        return gameFor(
            variant = GameVariant.TEXAS_HOLDEM,
            limitType = LimitType.NO_LIMIT,
            smallBlind = 1.0,
            bigBlind = 2.0,
            minDenomination = 1.0,
        ).apply {
            initialize(table)
            startHand()
            assertEquals(2, currentState.dealerSeatNumber, "First hand must put the dealer on seat 2")
        }
    }

    private val PokerGame.actor: PlayerState
        get() = assertNotNull(currentState.currentActor, "Expected a player to act in ${currentState.phase}")

    private val PokerGame.actorSeat: Int?
        get() = currentState.currentActorSeatNumber

    /** The call amount from the production [BettingManager], limited to the stack. */
    private fun PokerGame.amountToCall(): Double = assertNotNull(getActionRequest(), "No action request").amountToCall

    private fun PokerGame.call() = processAction(Action.Call(actor.player.id, amountToCall()))

    private fun PokerGame.check() = processAction(Action.Check(actor.player.id))

    private fun PokerGame.bet(amount: Double) = processAction(Action.Bet(actor.player.id, amount))

    private fun PokerGame.fold() = processAction(Action.Fold(actor.player.id))

    private fun PokerGame.allIn() = processAction(Action.AllIn(actor.player.id, actor.chips))

    private fun PokerGame.seatState(seat: Int): PlayerState = assertNotNull(currentState.table.getSeat(seat)?.playerState, "Seat $seat is empty")

    /**
     * Builds a [GameState] whose players in the hand have the given [stacks].
     * A player with chips is [PlayerStatus.ACTIVE]. A player with no chips is
     * [PlayerStatus.ALL_IN], so `playersInHand` includes them but the all-in rule
     * excludes them. Use it to set the opponents that [BettingManager.getValidActions]
     * inspects when it decides to offer ALL_IN.
     */
    private fun gameWith(vararg stacks: Double): GameState {
        val table = stacks.foldIndexed(Table.create("t", "Test", maxOf(stacks.size, 2))) { index, acc, chips ->
            acc.sitPlayer(
                seatNumber = index + 1,
                playerState = PlayerState(Player("opp${index + 1}", "Opp${index + 1}"), chips = chips)
                    .withStatus(if (chips > 0.0) PlayerStatus.ACTIVE else PlayerStatus.ALL_IN),
            )
        }
        return GameState(table = table)
    }

    /** Runs [act] for each actor until the phase changes. Fails if the phase does not change. */
    private fun PokerGame.actUntilPhaseChanges(act: PokerGame.() -> Unit) {
        val phase = currentState.phase
        repeat(MAX_ACTIONS) {
            if (currentState.phase != phase) return
            act()
        }
        fail("$phase did not end after $MAX_ACTIONS actions")
    }

    /** Calls or checks for each player until the flop is dealt. */
    private fun PokerGame.limpToFlop() {
        actUntilPhaseChanges { if (amountToCall() > 0.0) call() else check() }
        assertEquals(GamePhase.FLOP, currentState.phase, "Pre-flop did not end on the flop")
    }

    private fun PokerGame.checkStreet() = actUntilPhaseChanges { check() }

    private fun PokerGame.assertRanOutToShowdown() {
        assertEquals(GamePhase.SHOWDOWN, currentState.phase, "Hand did not reach showdown")
        assertEquals(5, currentState.communityCards.size, "Board was not dealt out")
    }

    @Test
    fun `river all-in call with AllIn action reaches showdown`() {
        val game = createGame(100.0, 100.0)

        game.limpToFlop()
        game.checkStreet() // flop
        game.checkStreet() // turn
        assertEquals(GamePhase.RIVER, game.currentState.phase)

        game.bet(20.0) // seat 1
        game.allIn() // seat 2 raises all-in to 98
        game.allIn() // seat 1 calls the rest of the stack with an AllIn action

        game.assertRanOutToShowdown()
    }

    @Test
    fun `river all-in call with Call action reaches showdown and marks player all-in`() {
        val game = createGame(100.0, 100.0)
        game.limpToFlop()
        game.checkStreet()
        game.checkStreet()

        game.bet(20.0) // seat 1
        game.allIn() // seat 2
        game.call() // seat 1 calls 78, the whole stack

        assertEquals(PlayerStatus.ALL_IN, game.seatState(1).status)
        assertEquals(0.0, game.seatState(1).chips)
        game.assertRanOutToShowdown()
    }

    @Test
    fun `player facing a bet is prompted when two opponents are all-in`() {
        val game = createGame(100.0, 100.0, 100.0)
        // Dealer 2, SB 3, BB 1. Pre-flop order: 2, 3, 1.

        game.allIn() // seat 2
        game.allIn() // seat 3

        assertEquals(GamePhase.PRE_FLOP, game.currentState.phase)
        assertEquals(1, game.actorSeat, "Big blind must act on the all-ins")

        game.call()
        game.assertRanOutToShowdown()
    }

    @Test
    fun `flop all-in and call with equal stacks runs out to showdown`() {
        val game = createGame(100.0, 100.0)
        game.limpToFlop()

        game.allIn() // seat 1
        game.call() // seat 2

        game.assertRanOutToShowdown()
    }

    @Test
    fun `remaining active player is not prompted when opponent is all-in`() {
        val game = createGame(100.0, 50.0)
        game.limpToFlop()
        // Heads-up post-flop: seat 1 (non-dealer) acts first.
        assertEquals(1, game.actorSeat)

        game.check() // seat 1
        game.allIn() // seat 2, 48
        game.call() // seat 1 calls 48 and keeps 50

        assertEquals(PlayerStatus.ACTIVE, game.seatState(1).status)
        game.assertRanOutToShowdown()
    }

    @Test
    fun `short all-in keeps minimum raise and lets the bettor respond`() {
        val game = createGame(100.0, 27.0)
        game.limpToFlop()

        game.bet(20.0) // seat 1
        game.allIn() // seat 2, 25 total: a raise of 5, less than the 20 minimum

        val round = assertNotNull(game.currentState.bettingRound)
        assertEquals(25.0, round.currentBet)
        assertEquals(20.0, round.minimumRaise, "Short all-in must not lower the minimum raise")
        assertEquals(1, game.actorSeat, "Bettor must respond to the extra 5")

        game.call()
        game.assertRanOutToShowdown()
    }

    @Test
    fun `full all-in raise sets minimum raise to the raise size`() {
        val game = createGame(100.0, 100.0)
        game.limpToFlop()

        game.bet(10.0) // seat 1
        game.allIn() // seat 2, 98 total: a raise of 88

        assertEquals(88.0, assertNotNull(game.currentState.bettingRound).minimumRaise)
    }

    @Test
    fun `bet of the whole stack marks the bettor all-in`() {
        val game = createGame(100.0, 100.0)
        game.limpToFlop()

        game.bet(98.0) // seat 1 bets the whole stack

        assertEquals(PlayerStatus.ALL_IN, game.seatState(1).status)
        game.call() // seat 2
        game.assertRanOutToShowdown()
    }

    @Test
    fun `next actor after a fold is the next seat clockwise`() {
        val game = createGame(100.0, 100.0, 100.0, 100.0, 100.0)
        // Dealer 2. Post-flop order: 3, 4, 5, 1, 2.
        game.limpToFlop()
        assertEquals(3, game.actorSeat)

        game.bet(10.0) // seat 3
        game.fold() // seat 4

        assertEquals(5, game.actorSeat, "Seat 5 is next after seat 4, not seat 1")
    }

    @Test
    fun `all-in is not offered when the stack only covers the call`() {
        val manager = BettingManager(BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0))
        val shortStack = PlayerState(Player("p", "P"), chips = 30.0)

        val request = manager.getValidActions(
            game = gameWith(100.0),
            playerState = shortStack,
            currentBet = 50.0,
            potSize = 100.0,
            minRaise = 2.0,
        )

        assertEquals(setOf(ActionType.FOLD, ActionType.CALL), request.validActions)
        assertEquals(30.0, request.amountToCall)
    }

    @Test
    fun `all-in is offered when the stack covers more than the call and an opponent has chips`() {
        val manager = BettingManager(BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0))
        val bigStack = PlayerState(Player("p", "P"), chips = 100.0)

        // The opponent has an equal 100-chip stack, so the opponent can contest the all-in.
        val request = manager.getValidActions(
            game = gameWith(100.0),
            playerState = bigStack,
            currentBet = 50.0,
            potSize = 100.0,
            minRaise = 2.0,
        )

        assertTrue(ActionType.ALL_IN in request.validActions)
        assertFalse(ActionType.CHECK in request.validActions)
    }

    @Test
    fun `all-in is not offered when every opponent is already all-in`() {
        val manager = BettingManager(BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0))
        val bigStack = PlayerState(Player("p", "P"), chips = 100.0)

        // The only opponent has no chips left, so no player can contest the all-in.
        val request = manager.getValidActions(
            game = gameWith(0.0),
            playerState = bigStack,
            currentBet = 50.0,
            potSize = 100.0,
            minRaise = 2.0,
        )

        assertFalse(ActionType.ALL_IN in request.validActions, "No opponent has chips, so the all-in is hidden")
        assertTrue(ActionType.RAISE in request.validActions, "The player can still raise")
    }

    @Test
    fun `all-in is offered through getActionRequest when an opponent has chips`() {
        val game = createGame(100.0, 100.0)
        game.limpToFlop()

        game.bet(20.0) // seat 1 bets; seat 2 now faces the bet

        val request = assertNotNull(game.getActionRequest(), "Seat 2 must have an action request")
        assertTrue(
            ActionType.ALL_IN in request.validActions,
            "Facing a bet with an opponent who has chips, all-in is offered",
        )
    }

    private companion object {
        const val MAX_ACTIONS = 20
    }
}
