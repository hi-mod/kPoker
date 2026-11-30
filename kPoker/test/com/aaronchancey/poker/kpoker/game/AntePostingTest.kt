package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.betting.BettingStructure
import com.aaronchancey.poker.kpoker.betting.BlindType
import com.aaronchancey.poker.kpoker.core.CardVisibility
import com.aaronchancey.poker.kpoker.dealing.CardDealer
import com.aaronchancey.poker.kpoker.dealing.DealResult
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.PlayerStatus
import com.aaronchancey.poker.kpoker.player.Table
import com.aaronchancey.poker.kpoker.variants.ShowdownOpsImpl
import com.aaronchancey.poker.kpoker.variants.TexasHoldemMetaData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Characterization tests for `PokerGame.postAntes`.
 *
 * `postAntes` is private, so the tests drive it through [PokerGame.startHand] and assert the
 * observable output: the dead money in the pot, the per-player [GameEvent.BlindPosted] events with
 * [BlindType.ANTE], the chip deductions, and the [PlayerStatus.ALL_IN] transition.
 *
 * The tests pin the current output. If a rewrite of `postAntes` keeps the same output, the tests
 * still pass.
 */
class AntePostingTest {

    class NoOpDealer : CardDealer {
        override fun dealHoleCards(
            state: GameState,
            cardsPerPlayer: Int,
            visibilityPattern: List<CardVisibility>?,
        ): DealResult.HoleCards = DealResult.HoleCards(state, emptyMap())

        override fun dealCommunityCards(
            state: GameState,
            count: Int,
            burnFirst: Boolean,
        ): DealResult.CommunityCards = DealResult.CommunityCards(state, emptyList())
    }

    class TestStrategy(private val showdownOps: ShowdownOps) :
        VariantStrategy,
        ShowdownOps by showdownOps {
        override val metadata = TexasHoldemMetaData
        override val gameVariant = GameVariant.TEXAS_HOLDEM
        override fun evaluateHands(state: GameState): List<Winner> = emptyList()
    }

    private data class HandResult(val state: GameState, val events: List<GameEvent>)

    private fun createGame(structure: BettingStructure): PokerGame = PokerGame(structure, TestStrategy(ShowdownOpsImpl()), NoOpDealer())

    /** Builds one seated player. The player id and name share one value for easy lookup. */
    private fun seat(
        number: Int,
        id: String,
        chips: Double,
        status: PlayerStatus = PlayerStatus.WAITING,
    ): Pair<Int, PlayerState> = number to PlayerState(Player(id, id), chips, status = status)

    /** Starts one hand with the given [structure] and [seats], and captures the emitted events. */
    private fun playHand(
        structure: BettingStructure,
        seats: List<Pair<Int, PlayerState>>,
    ): HandResult {
        val game = createGame(structure)
        val table = seats.fold(Table.create("1", "Table", 9)) { acc, (number, playerState) ->
            acc.sitPlayer(number, playerState)
        }
        game.initialize(table)

        val events = mutableListOf<GameEvent>()
        game.addEventListener { events.add(it) }
        game.startHand()

        return HandResult(game.currentState, events)
    }

    /** Returns the ante events only. Blind events and other events are removed. */
    private fun List<GameEvent>.antePosts(): List<GameEvent.BlindPosted> = filterIsInstance<GameEvent.BlindPosted>().filter { it.blindType == BlindType.ANTE }

    /**
     * Returns the chips a player still controls: the stack plus any blind committed this round.
     *
     * A blind moves chips from the stack into [PlayerState.currentBet], so the chips stay with the
     * player. An ante leaves the player for the pot. So this value drops by the ante only, and the
     * drop does not depend on the dealer button or the blind positions.
     */
    private fun GameState.controlledChipsAt(seatNumber: Int): Double {
        val playerState = table.getSeat(seatNumber)?.playerState ?: return 0.0
        return playerState.chips + playerState.currentBet
    }

    /** Returns every chip in play: each stack, each committed blind, and the pot. */
    private fun GameState.totalChipsInPlay(): Double = table.seats.mapNotNull { it.playerState }.sumOf { it.chips + it.currentBet } + potManager.totalPot

    @Test
    fun `zero ante posts nothing`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 0.0),
            listOf(seat(1, "1", 100.0), seat(2, "2", 100.0)),
        )

        // Blinds stay with the players until collection, so an empty ante leaves the pot at zero.
        assertEquals(0.0, result.state.potManager.totalPot)
        assertEquals(0, result.events.antePosts().size)
    }

    @Test
    fun `null ante posts nothing`() {
        // noLimit leaves ante null when the caller omits it. This is the null branch of postAntes.
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0),
            listOf(seat(1, "1", 100.0), seat(2, "2", 100.0)),
        )

        assertEquals(0.0, result.state.potManager.totalPot)
        assertEquals(0, result.events.antePosts().size)
    }

    @Test
    fun `every eligible player pays one ante into the pot`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 0.5),
            listOf(seat(1, "1", 100.0), seat(2, "2", 100.0), seat(3, "3", 100.0)),
        )

        // 3 antes of 0.5 = 1.5. The pot holds the antes only; the blinds stay with the players.
        assertEquals(1.5, result.state.potManager.totalPot)

        val antes = result.events.antePosts()
        assertEquals(3, antes.size)
        assertTrue(antes.all { it.amount == 0.5 })

        // Each player's controllable chips drop by exactly the 0.5 ante, whatever the blind position.
        // This catches an ante that posts to the pot but never leaves the player's stack.
        listOf(1, 2, 3).forEach { seatNumber ->
            assertEquals(99.5, result.state.controlledChipsAt(seatNumber))
        }

        // No chips appear or vanish: stacks + committed blinds + pot equal the starting 300.
        assertEquals(300.0, result.state.totalChipsInPlay())

        // The ante is dead money, not a live bet, so currentBet reflects only the big blind.
        assertEquals(2.0, result.state.bettingRound?.currentBet)
    }

    @Test
    fun `a stack smaller than the ante pays all of it and goes all in`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 5.0),
            listOf(seat(1, "1", 100.0), seat(2, "2", 100.0), seat(3, "3", 3.0)),
        )

        // Antes: 5 + 5 + 3 = 13 in dead money.
        assertEquals(13.0, result.state.potManager.totalPot)

        val shortStack = result.state.table.getSeat(3)?.playerState
        assertEquals(0.0, shortStack?.chips)
        assertEquals(PlayerStatus.ALL_IN, shortStack?.status)

        val shortAnte = result.events.antePosts().find { it.playerId == "3" }
        assertEquals(3.0, shortAnte?.amount)

        // Full stacks drop by the full 5.0 ante; the short stack drops by its whole 3.0.
        assertEquals(95.0, result.state.controlledChipsAt(1))
        assertEquals(95.0, result.state.controlledChipsAt(2))
        assertEquals(0.0, result.state.controlledChipsAt(3))

        // 200 + 3 = 203 chips start; antes move 13 to the pot but create nothing.
        assertEquals(203.0, result.state.totalChipsInPlay())
    }

    @Test
    fun `a sitting out player pays no ante`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 1.0),
            listOf(
                seat(1, "1", 100.0),
                seat(2, "2", 100.0),
                seat(3, "3", 100.0, status = PlayerStatus.SITTING_OUT),
            ),
        )

        // Only 2 players pay the ante of 1.0 each.
        assertEquals(2.0, result.state.potManager.totalPot)
        assertEquals(100.0, result.state.table.getSeat(3)?.playerState?.chips)

        val antes = result.events.antePosts()
        assertEquals(2, antes.size)
        assertTrue(antes.none { it.playerId == "3" })

        // The two payers each drop by the 1.0 ante; the sitting-out player keeps a full stack.
        assertEquals(99.0, result.state.controlledChipsAt(1))
        assertEquals(99.0, result.state.controlledChipsAt(2))
        assertEquals(100.0, result.state.controlledChipsAt(3))
        assertEquals(300.0, result.state.totalChipsInPlay())
    }

    @Test
    fun `a seated player with no chips pays no ante`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 1.0),
            listOf(
                seat(1, "1", 100.0),
                seat(2, "2", 100.0),
                seat(3, "3", 0.0),
            ),
        )

        // seatsWithChips removes the 0-chip player before the ante loop runs.
        assertEquals(2.0, result.state.potManager.totalPot)

        val antes = result.events.antePosts()
        assertEquals(2, antes.size)
        assertTrue(antes.none { it.playerId == "3" })

        // The two payers drop by the 1.0 ante; the broke player stays at 0.
        assertEquals(99.0, result.state.controlledChipsAt(1))
        assertEquals(99.0, result.state.controlledChipsAt(2))
        assertEquals(0.0, result.state.controlledChipsAt(3))

        // 100 + 100 + 0 = 200 chips start; antes move 2 to the pot but create nothing.
        assertEquals(200.0, result.state.totalChipsInPlay())
    }

    @Test
    fun `the ante pot lists exactly the players who paid`() {
        val result = playHand(
            BettingStructure.noLimit(smallBlind = 1.0, bigBlind = 2.0, ante = 1.0),
            listOf(
                seat(1, "1", 100.0),
                seat(2, "2", 100.0),
                seat(3, "3", 100.0, status = PlayerStatus.SITTING_OUT),
            ),
        )

        // postAntes passes the ids of the payers to PotManager.addDeadMoney, which stores them on
        // the main pot. The sitting-out player "3" never pays, so the set must exclude it.
        val mainPot = result.state.potManager.pots.first()

        // Exact equality is the strong lock: it fails if a rewrite adds a non-payer or drops a payer.
        assertEquals(setOf("1", "2"), mainPot.eligiblePlayerIds)
    }
}
