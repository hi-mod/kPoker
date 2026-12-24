package com.aaronchancey.poker.kpoker.betting

import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.game.PokerGame
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests for [createAction], [calculateInitialBetAmount], and [calculateMinBetOrRaise].
 *
 * The first tests examine each function alone. The last tests send the created actions to a
 * [PokerGame], because the engine must accept each action that these functions create.
 */
class CreateActionTest {

    private val playerId = "p1"

    /** The player opens the betting. There is no bet to call. */
    private val openingRequest = ActionRequest(
        playerId = playerId,
        validActions = setOf(ActionType.CHECK, ActionType.BET, ActionType.ALL_IN),
        minimumBet = 2.0,
        minimumRaise = 2.0,
        maximumBet = 100.0,
        amountToCall = 0.0,
        minimumDenomination = 1.0,
        bettingType = LimitType.NO_LIMIT,
    )

    /** The player has no chips in the round and must call a bet of 10. */
    private val facingBetRequest = openingRequest.copy(
        validActions = setOf(ActionType.FOLD, ActionType.CALL, ActionType.RAISE, ActionType.ALL_IN),
        minimumBet = 10.0,
        minimumRaise = 10.0,
        amountToCall = 10.0,
    )

    private fun ActionRequest.create(
        actionType: ActionType,
        betAmount: ChipAmount = 0.0,
        playerChips: ChipAmount = 100.0,
    ): Action = createAction(
        actionType = actionType,
        playerChips = playerChips,
        betAmount = betAmount,
    )

    @Test
    fun foldCreatesFold() = assertEquals(Action.Fold(playerId), facingBetRequest.create(ActionType.FOLD))

    @Test
    fun checkCreatesCheck() = assertEquals(Action.Check(playerId), openingRequest.create(ActionType.CHECK))

    @Test
    fun callUsesAmountToCallAndIgnoresBetAmount() = assertEquals(
        Action.Call(playerId, amount = 10.0),
        facingBetRequest.create(ActionType.CALL, betAmount = 55.0),
    )

    @Test
    fun betUsesBetAmount() = assertEquals(
        Action.Bet(playerId, amount = 15.0),
        openingRequest.create(ActionType.BET, betAmount = 15.0),
    )

    @Test
    fun raiseUsesBetAmountAsTotalBet() = assertEquals(
        Action.Raise(playerId, amount = 20.0, totalBet = 30.0),
        facingBetRequest.create(ActionType.RAISE, betAmount = 30.0),
    )

    /** The player already has 2 in the round, so the amount to call is less than the current bet. */
    @Test
    fun raiseAmountExcludesChipsAlreadyInRound() = assertEquals(
        Action.Raise(playerId, amount = 20.0, totalBet = 30.0),
        facingBetRequest.copy(amountToCall = 8.0).create(ActionType.RAISE, betAmount = 30.0),
    )

    @Test
    fun potRaiseAmountExcludesChipsAlreadyInRound() = assertEquals(
        Action.Raise(playerId, amount = 30.0, totalBet = 40.0),
        facingBetRequest
            .copy(bettingType = LimitType.POT_LIMIT, maximumBet = 40.0, amountToCall = 8.0)
            .create(ActionType.ALL_IN),
    )

    @Test
    fun noLimitAllInUsesFullStack() = assertEquals(
        Action.AllIn(playerId, amount = 100.0),
        facingBetRequest.create(ActionType.ALL_IN),
    )

    @Test
    fun noLimitAllInIgnoresMaximumBet() = assertEquals(
        Action.AllIn(playerId, amount = 100.0),
        openingRequest.copy(maximumBet = 40.0).create(ActionType.ALL_IN),
    )

    @Test
    fun potLimitAllInBetsPotWhenPotIsLessThanStack() = assertEquals(
        Action.Bet(playerId, amount = 40.0),
        openingRequest
            .copy(bettingType = LimitType.POT_LIMIT, maximumBet = 40.0)
            .create(ActionType.ALL_IN),
    )

    @Test
    fun potLimitAllInRaisesPotWhenPlayerFacesBet() = assertEquals(
        Action.Raise(playerId, amount = 30.0, totalBet = 40.0),
        facingBetRequest
            .copy(bettingType = LimitType.POT_LIMIT, maximumBet = 40.0)
            .create(ActionType.ALL_IN),
    )

    @Test
    fun potLimitAllInUsesFullStackWhenMaximumBetEqualsStack() = assertEquals(
        Action.AllIn(playerId, amount = 100.0),
        facingBetRequest
            .copy(bettingType = LimitType.POT_LIMIT, maximumBet = 100.0)
            .create(ActionType.ALL_IN),
    )

    @Test
    fun minimumIsMinimumBetWhenPlayerCanBet() = assertEquals(2.0, openingRequest.calculateMinBetOrRaise())

    @Test
    fun minimumIsBetPlusRaiseWhenPlayerFacesBet() = assertEquals(20.0, facingBetRequest.calculateMinBetOrRaise())

    @Test
    fun initialAmountIsMinimumWhenStackCoversIt() = assertEquals(20.0, facingBetRequest.calculateInitialBetAmount())

    @Test
    fun initialAmountIsCappedAtMaximumBet() = assertEquals(15.0, facingBetRequest.copy(maximumBet = 15.0).calculateInitialBetAmount())

    @Test
    fun engineAcceptsMinimumRaiseFromSmallBlind() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT)

        game.act(ActionType.RAISE)

        assertEquals(4.0, game.currentState.bettingRound?.currentBet)
    }

    /** The pot is 3. After a call of 1 the pot is 4, so the largest raise is 4 more than the big blind of 2. */
    @Test
    fun engineAcceptsPotRaiseFromSmallBlind() {
        val game = startHeadsUpGame(LimitType.POT_LIMIT)

        game.act(ActionType.ALL_IN)

        assertEquals(6.0, game.currentState.bettingRound?.currentBet)
    }

    @Test
    fun engineAcceptsMinimumBetAfterFlop() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT)
        game.act(ActionType.CALL)
        game.act(ActionType.CHECK)

        game.act(ActionType.BET)

        assertEquals(2.0, game.currentState.bettingRound?.currentBet)
    }

    @Test
    fun engineAcceptsEachFixedLimitRaise() {
        val game = startHeadsUpGame(LimitType.FIXED_LIMIT)

        val totalBets = List(3) {
            game.act(ActionType.RAISE)
            game.currentState.bettingRound?.currentBet
        }

        assertEquals(listOf<ChipAmount?>(4.0, 6.0, 8.0), totalBets)
    }

    @Test
    fun engineRejectsFixedLimitRaiseOfTwoBets() {
        val game = startHeadsUpGame(LimitType.FIXED_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        assertFailsWith<IllegalArgumentException> {
            game.processAction(Action.Raise(request.playerId, amount = 4.0, totalBet = 6.0))
        }
    }

    /** The amount is legal, but the total bet is more than the stack. */
    @Test
    fun engineRejectsRaiseWithTotalBetAboveStack() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        assertFailsWith<IllegalArgumentException> {
            game.processAction(Action.Raise(request.playerId, amount = 2.0, totalBet = 1000.0))
        }
    }

    /** The small blind has 1 in the round and 99 in the stack, so the largest total bet is 100. */
    @Test
    fun engineRejectsNoLimitRaiseOneChipAboveStack() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        assertFailsWith<IllegalArgumentException> {
            game.processAction(Action.Raise(request.playerId, amount = 99.0, totalBet = 101.0))
        }
    }

    @Test
    fun engineAcceptsNoLimitRaiseOfFullStack() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        game.processAction(request.createAction(ActionType.RAISE, playerChips = 99.0, betAmount = request.maximumBet))

        assertEquals(100.0, game.currentState.bettingRound?.currentBet)
        assertEquals(0.0, game.currentState.table.getPlayerSeat(request.playerId)?.playerState?.chips)
    }

    @Test
    fun fixedLimitRefusesAllInFromDeepStack() {
        val game = startHeadsUpGame(LimitType.FIXED_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        assertFalse(ActionType.ALL_IN in request.validActions)
        assertFailsWith<IllegalArgumentException> {
            game.processAction(Action.AllIn(request.playerId, amount = 99.0))
        }
    }

    /** A stack of 3 is less than the fixed raise to 4. */
    @Test
    fun fixedLimitPermitsShortAllIn() {
        val game = startHeadsUpGame(LimitType.FIXED_LIMIT, chips = 3.0)

        assertTrue(ActionType.ALL_IN in checkNotNull(game.getActionRequest()).validActions)
        game.act(ActionType.ALL_IN)

        assertEquals(3.0, game.currentState.bettingRound?.currentBet)
    }

    @Test
    fun potLimitOffersAllInToDeepStack() {
        val game = startHeadsUpGame(LimitType.POT_LIMIT)

        assertTrue(ActionType.ALL_IN in checkNotNull(game.getActionRequest()).validActions)
    }

    @Test
    fun engineRejectsPotLimitAllInAbovePot() {
        val game = startHeadsUpGame(LimitType.POT_LIMIT)
        val request = checkNotNull(game.getActionRequest())

        assertFailsWith<IllegalArgumentException> {
            game.processAction(Action.AllIn(request.playerId, amount = 99.0))
        }
    }

    /** The pot limit is a total bet of 6. Stacks of 5 and 6 go all-in, and larger stacks raise the pot. */
    @Test
    fun potLimitAllInStopsAtPotLimit() {
        val totalBets = listOf(5.0, 6.0, 7.0, 8.0).map { chips ->
            val game = startHeadsUpGame(LimitType.POT_LIMIT, chips = chips)
            game.act(ActionType.ALL_IN)
            game.currentState.lastAction?.let { it is Action.AllIn } to game.currentState.bettingRound?.currentBet
        }

        assertEquals(
            listOf<Pair<Boolean?, ChipAmount?>>(true to 5.0, true to 6.0, false to 6.0, false to 6.0),
            totalBets,
        )
    }

    /** The stack covers the call, but it does not cover the minimum raise to 4. */
    @Test
    fun shortStackIsNotOfferedRaise() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT, chips = 3.0)

        assertFalse(ActionType.RAISE in checkNotNull(game.getActionRequest()).validActions)
    }

    @Test
    fun engineAcceptsMinimumRaiseFromShortStack() {
        val game = startHeadsUpGame(LimitType.NO_LIMIT, chips = 5.0)

        game.act(ActionType.RAISE)

        assertEquals(4.0, game.currentState.bettingRound?.currentBet)
    }

    /** Starts a hand with blinds of 1 and 2, and two stacks of [chips]. The small blind acts first. */
    private fun startHeadsUpGame(
        limitType: LimitType,
        chips: ChipAmount = 100.0,
    ): PokerGame = gameFor(
        variant = GameVariant.TEXAS_HOLDEM,
        limitType = limitType,
        smallBlind = 1.0,
        bigBlind = 2.0,
        minDenomination = 1.0,
    ).apply {
        initialize(
            Table.create("1", "Heads Up Table", 2)
                .sitPlayer(1, PlayerState(Player("p1", "Alice"), chips = chips))
                .sitPlayer(2, PlayerState(Player("p2", "Bob"), chips = chips)),
        )
        startHand()
    }

    /** Creates an action of [actionType] with the initial bet amount, then sends it to the engine. */
    private fun PokerGame.act(actionType: ActionType) {
        val request = checkNotNull(getActionRequest())
        val actor = checkNotNull(currentState.currentActor)
        processAction(
            request.createAction(
                actionType = actionType,
                playerChips = actor.chips,
                betAmount = request.calculateInitialBetAmount(),
            ),
        )
    }
}
