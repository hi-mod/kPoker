package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.BettingManager
import com.aaronchancey.poker.kpoker.betting.BettingRound
import com.aaronchancey.poker.kpoker.betting.BettingRoundType
import com.aaronchancey.poker.kpoker.betting.BettingStructure
import com.aaronchancey.poker.kpoker.betting.BettingStructure.Companion.bettingStructureFor
import com.aaronchancey.poker.kpoker.betting.BlindType
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.betting.ShowdownActionType
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.core.Deck
import com.aaronchancey.poker.kpoker.dealing.CardDealer
import com.aaronchancey.poker.kpoker.dealing.StandardDealer
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GameVariant.Companion.strategyFor
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerId
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.PlayerStatus
import com.aaronchancey.poker.kpoker.player.PotManager
import com.aaronchancey.poker.kpoker.player.ShowdownStatus
import com.aaronchancey.poker.kpoker.player.Table
import com.aaronchancey.poker.kpoker.rake.RakeCalculator
import kotlin.time.Clock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Runs the hands of poker at one table.
 *
 * The game keeps an immutable [GameState]. Each action makes a new state and sends [GameEvent] values to the listeners.
 * Subclasses supply the variant rules through [variantStrategy] and can override the steps of a hand, for example [postAntes].
 *
 * @param bettingStructure the blinds, the ante, and the type of betting limit.
 * @param variantStrategy the rules of the variant, for example Texas Hold'em or Omaha.
 * @param cardDealer the source of the cards for each hand.
 * @param rakeCalculator the rake rule. If this value is `null`, the game takes no rake.
 * @param clock the time source for the timestamps of the events. The default is [Clock.System].
 */
class PokerGame(
    private val bettingStructure: BettingStructure,
    private val variantStrategy: VariantStrategy,
    private val cardDealer: CardDealer = StandardDealer(),
    private val rakeCalculator: RakeCalculator? = null,
    private val clock: Clock = Clock.System,
) {
    private var state: GameState = GameState(Table.create("1", "Default", 9))

    private val bettingManager = BettingManager(bettingStructure)
    private val eventListeners = mutableListOf<(GameEvent) -> Unit>()

    val currentState: GameState get() = state

    // Delegated properties from strategy
    val gameVariant: GameVariant get() = variantStrategy.gameVariant
    val variantName: String get() = variantStrategy.metadata.name
    val holeCardCount: Int get() = variantStrategy.metadata.holeCardCount
    val usesCommunityCards: Boolean get() = variantStrategy.metadata.usesCommunityCards

    fun addEventListener(listener: (GameEvent) -> Unit) {
        eventListeners.add(listener)
    }

    fun removeEventListener(listener: (GameEvent) -> Unit) {
        eventListeners.remove(listener)
    }

    private fun emit(event: GameEvent) {
        eventListeners.forEach { it(event) }
    }

    /** The current time in epoch milliseconds, for an event timestamp. */
    private fun now(): Long = clock.now().toEpochMilliseconds()

    /**
     * Moves the game to [phase] and emits the [GameEvent.PhaseChanged] boundary.
     *
     * The emit happens before the caller deals that street's cards, so a consumer that reads the event stream
     * sees the street boundary before the cards of the street.
     */
    private fun transitionTo(phase: GamePhase) {
        state = state.withPhase(phase)
        emit(GameEvent.PhaseChanged(phase, now()))
    }

    fun evaluateHands(): List<Winner> = variantStrategy.evaluateHands(state)

    /**
     * Deal hole cards to all active players using the [CardDealer].
     * Override in subclasses only if variant needs custom dealing behavior.
     */
    fun dealHoleCards() {
        state = state.withPhase(GamePhase.DEALING)

        (val updatedState, val dealtCards) = cardDealer.dealHoleCards(state, holeCardCount)
        state = updatedState

        // Emit events for each player's dealt cards
        dealtCards.forEach { [playerId, cards] ->
            emit(GameEvent.HoleCardsDealt(playerId, cards, now()))
        }
    }

    // Common game flow
    fun initialize(table: Table) {
        state = GameState(table = table, variant = gameVariant)
        emit(GameEvent.GameInitialized(state, now()))
    }

    fun restoreState(gameState: GameState) {
        // Ensure the restored state has the correct variant for this Game instance
        // This fixes issues where state is deserialized with default variant (Texas Hold'em)
        state = gameState.copy(variant = gameVariant)
        emit(GameEvent.GameInitialized(state, now()))
    }

    fun updateTable(table: Table) {
        state = state.withTable(table)
    }

    /**
     * Removes a player from an in-progress hand.
     *
     * Folds the player (even if it's not their turn), removes them from pot
     * eligibility, and advances the game flow. This properly handles the case
     * where only one player remains — awarding the pot and emitting [GameEvent.HandComplete].
     *
     * Call this before removing the player from the table (via [Table.standPlayer])
     * to avoid leaving the hand in a stuck state.
     *
     * @throws IllegalArgumentException if the player is not seated
     */
    fun removePlayerMidHand(playerId: PlayerId) {
        if (!state.isHandInProgress) return

        val seat = state.table.getPlayerSeat(playerId)
            ?: throw IllegalArgumentException("Player $playerId is not seated")
        val playerState = seat.playerState!!

        // Only need to handle players that are still in the hand
        if (playerState.status !in listOf(PlayerStatus.ACTIVE, PlayerStatus.ALL_IN)) return

        val wasCurrentActor = state.currentActor?.player?.id == playerId

        // Fold the player and remove from pot eligibility
        state = state.withTable(
            state.table.updatePlayerState(playerId) {
                it.withStatus(PlayerStatus.FOLDED).markActed()
            },
        )
        state = state.copy(potManager = state.potManager.removePlayer(playerId))
        emit(GameEvent.ActionTaken(Action.Fold(playerId), now()))

        // If it was their turn, advance the game flow
        if (wasCurrentActor) {
            setNextActor()
        } else {
            // Not their turn, but check if only one player remains
            val playersInHand = state.table.getPlayersInHand()
            if (playersInHand.size <= 1) {
                endBettingRound()
            }
        }
    }

    /**
     * Toggles a player's sit-out status.
     *
     * If the player is currently sitting out, they return to WAITING.
     * If the player is WAITING (not in a hand), they sit out immediately.
     * If the player is in an active hand (ACTIVE/ALL_IN), they will be marked
     * to sit out after the current hand completes.
     *
     * @return true if the player is now sitting out, false if they returned to play
     * @throws IllegalArgumentException if player is not seated
     */
    fun toggleSitOut(playerId: PlayerId): Boolean {
        val seat = state.table.getPlayerSeat(playerId)
            ?: throw IllegalArgumentException("Player $playerId is not seated")
        val playerState = seat.playerState!!

        return when (playerState.status) {
            PlayerStatus.SITTING_OUT -> {
                state = state.withTable(
                    state.table.updatePlayerState(playerId) { it.withStatus(PlayerStatus.WAITING) },
                )
                emit(GameEvent.PlayerSatIn(playerId, now()))
                false
            }

            PlayerStatus.WAITING -> {
                state = state.withTable(
                    state.table.updatePlayerState(playerId) { it.withStatus(PlayerStatus.SITTING_OUT) },
                )
                emit(GameEvent.PlayerSatOut(playerId, now()))
                true
            }

            // Player is in a hand - mark for sit-out after hand completes
            PlayerStatus.ACTIVE, PlayerStatus.ALL_IN, PlayerStatus.FOLDED -> {
                state = state.withTable(
                    state.table.updatePlayerState(playerId) { it.copy(sitOutNextHand = true) },
                )
                emit(GameEvent.PlayerSatOut(playerId, now()))
                true
            }

            PlayerStatus.DISCONNECTED -> {
                // Disconnected players are handled by reconnection logic
                false
            }
        }
    }

    fun startHand(): GameState {
        require(!state.isHandInProgress) { "Hand already in progress" }

        // Reset first so sitOutNextHand converts to SITTING_OUT before the eligibility check
        state = state.withTable(state.table.mapPlayerStates { it.resetForNewHand() })

        require(state.table.eligiblePlayerCount >= 2) { "Need at least 2 players with chips" }

        state = state.copy(
            phase = GamePhase.STARTING,
            deck = Deck.standard(),
            communityCards = emptyList(),
            potManager = PotManager(),
            winners = emptyList(),
            rake = 0.0,
            handNumber = state.handNumber + 1,
        )

        advanceDealer()

        emit(GameEvent.HandStarted(state.handNumber, state.dealerSeatNumber, now()))

        postAntes()
        postBlinds()
        dealHoleCards()

        transitionTo(GamePhase.PRE_FLOP)
        startBettingRound(BettingRoundType.PRE_FLOP)

        return state
    }

    /**
     * Returns seat numbers of players with chips, sorted.
     * Used for dealer button and blind posting - only players who can participate.
     */
    private fun getSortedEligibleSeatNumbers(): List<Int> = state.table.seatsWithChips.map { it.number }.sorted()

    private fun getSeatAtOffset(startSeat: Int, offset: Int, seats: List<Int>): Int {
        if (seats.isEmpty()) return startSeat
        val startIndex = seats.indexOf(startSeat)
        if (startIndex == -1) return seats.first() // Fallback
        val nextIndex = (startIndex + offset) % seats.size
        return seats[nextIndex]
    }

    /**
     * Moves the dealer button clockwise to the next seat that has chips.
     *
     * The function also updates [PlayerState.isDealer] for each seated player. Only the new dealer has the value `true`.
     */
    private fun advanceDealer() {
        val eligibleSeats = getSortedEligibleSeatNumbers()
        val newDealerSeat = getSeatAtOffset(state.dealerSeatNumber, 1, eligibleSeats)

        val newSeats = state.table.seats.map { seat ->
            val ps = seat.playerState ?: return@map seat
            val shouldDeal = seat.number == newDealerSeat
            if (ps.isDealer == shouldDeal) {
                seat
            } else {
                seat.copy(playerState = ps.copy(isDealer = shouldDeal))
            }
        }

        state = state
            .copy(dealerSeatNumber = newDealerSeat)
            .withTable(state.table.copy(seats = newSeats))
    }

    data class AntePayment(
        val seatNumber: Int,
        val playerId: PlayerId,
        val newChips: ChipAmount,
        val amount: ChipAmount,
        val newStatus: PlayerStatus,
    )

    /**
     * Takes the ante from each player who has chips and adds the total to the pot as dead money.
     *
     * The ante does not count as a bet in the current round.
     * If a stack is smaller than the ante, the player pays the full stack and becomes [PlayerStatus.ALL_IN].
     * The function sends one [GameEvent.BlindPosted] event with [BlindType.ANTE] for each payment.
     * If the ante is zero, the function does nothing.
     */
    private fun postAntes() {
        val anteAmount = bettingStructure.ante
        if (anteAmount == null || anteAmount <= 0) return

        val eligibleSeats = state.table.seatsWithChips
        if (eligibleSeats.isEmpty()) return

        val payments = eligibleSeats
            .filter { it.playerState != null && it.playerState.chips > 0.0 }
            .mapNotNull { seat ->
                if (seat.player == null) return@mapNotNull null
                if (seat.playerState == null) return@mapNotNull null
                val actualAnte = minOf(anteAmount, seat.playerState.chips)
                val newChips = seat.playerState.chips - actualAnte
                AntePayment(
                    seatNumber = seat.number,
                    playerId = seat.player!!.id,
                    newChips = newChips,
                    amount = actualAnte,
                    newStatus = if (newChips == 0.0) PlayerStatus.ALL_IN else seat.playerState.status,
                )
            }

        val totalAntes = payments.sumOf { it.amount }
        val eligiblePlayerIds = payments.map { it.playerId }.toSet()

        state = state.copy(
            table = payments.fold(state.table) { table, (val seatNumber, val newChips, val newStatus) ->
                table.updateSeat(seatNumber) {
                    it.copy(
                        playerState = it.playerState?.copy(
                            chips = newChips,
                            status = newStatus,
                        ),
                    )
                }
            },
        )

        payments.forEach { (val playerId, val amount) ->
            emit(GameEvent.BlindPosted(playerId, amount, BlindType.ANTE, now()))
        }

        if (totalAntes > 0) {
            state = state.copy(
                potManager = state.potManager.addDeadMoney(totalAntes, eligiblePlayerIds),
            )
        }
    }

    private fun postBlinds() {
        val eligibleSeats = getSortedEligibleSeatNumbers()

        val smallBlindSeat: Int
        val bigBlindSeat: Int

        if (eligibleSeats.size == 2) {
            // In Heads-Up, Dealer is SB, other player is BB
            smallBlindSeat = state.dealerSeatNumber
            bigBlindSeat = getSeatAtOffset(state.dealerSeatNumber, 1, eligibleSeats)
        } else {
            // Multi-player: SB is dealer + 1, BB is dealer + 2
            smallBlindSeat = getSeatAtOffset(state.dealerSeatNumber, 1, eligibleSeats)
            bigBlindSeat = getSeatAtOffset(state.dealerSeatNumber, 2, eligibleSeats)
        }

        // Post small blind
        postBlind(smallBlindSeat, bettingStructure.smallBlind, BlindType.SMALL_BLIND)
        // Post big blind
        postBlind(bigBlindSeat, bettingStructure.bigBlind, BlindType.BIG_BLIND)

        state = state.withPhase(GamePhase.POSTING_BLINDS)
    }

    private fun postBlind(seatNumber: Int, amount: ChipAmount, blindType: BlindType) {
        val seat = state.table.getSeat(seatNumber) ?: return
        (val player, val chips) = seat.playerState ?: return

        val actualAmount = minOf(amount, chips)
        val action = Action.PostBlind(player.id, actualAmount, blindType)

        val table = state.table.updateSeat(seatNumber) { s ->
            s.updatePlayerState { ps ->
                ps.copy(
                    chips = ps.chips - actualAmount,
                    currentBet = actualAmount,
                    totalBetThisRound = actualAmount, // Track blind as part of round bet
                    isSmallBlind = blindType == BlindType.SMALL_BLIND,
                    isBigBlind = blindType == BlindType.BIG_BLIND,
                    status = if (ps.chips - actualAmount == 0.0) PlayerStatus.ALL_IN else PlayerStatus.ACTIVE,
                )
            }
        }

        // Blind stays with player until end of round
        state = state.withTable(table).withLastAction(action)
        emit(GameEvent.BlindPosted(player.id, actualAmount, blindType, now()))
    }

    private fun startBettingRound(type: BettingRoundType) {
        val round = BettingRound(
            type = type,
            currentBet = if (type == BettingRoundType.PRE_FLOP) bettingStructure.bigBlind else 0.0,
            minimumRaise = bettingStructure.bigBlind,
            lastRaiseAmount = bettingStructure.bigBlind,
        )

        state = state.withBettingRound(round)
        setNextActor()
    }

    /**
     * Selects the next player who must act, or ends the betting round.
     *
     * The search goes clockwise from the seat after the current actor. The function selects the first
     * [PlayerStatus.ACTIVE] player who has not acted. At the start of a round, there is no current actor.
     * Then the search starts after the big blind before the flop, and after the dealer on later streets.
     *
     * The function calls [endBettingRound] in these conditions:
     * - One player or no player is left in the hand.
     * - No active player must act.
     * - Only one active player is left, and that player has no bet to call. All other players in the hand are all-in.
     *
     * If there is no betting round, the function does nothing.
     */
    private fun setNextActor() {
        val playersInHandCount = state.table.getPlayersInHand().size
        if (playersInHandCount <= 1) {
            endBettingRound()
            return
        }

        val round = state.bettingRound ?: return

        val occupied = state.table.occupiedSeats

        // Players who can still make a decision. ALL_IN and FOLDED players never act.
        val activeSeats = occupied
            .mapNotNull { (val number, val playerState) -> playerState?.takeIf { it.isActive }?.let { number to it } }
            .sortedBy { [number, _] -> number }

        // The search starts after this seat. At the start of a round there is no actor yet.
        val currentSeat = state.currentActorSeatNumber ?: if (state.phase == GamePhase.PRE_FLOP) {
            occupied.find { it.playerState?.isBigBlind == true }?.number ?: state.dealerSeatNumber
        } else {
            state.dealerSeatNumber
        }

        // Wrap clockwise from the seat after currentSeat.
        val waiting = activeSeats.filter { [_, ps] -> ps.canAct }
        val [nextSeat, nextState] = waiting.firstOrNull { [number, _] -> number > currentSeat }
            ?: waiting.firstOrNull()
            ?: return endBettingRound()

        // A lone active player with no bet to call has no opponent and no decision.
        if (activeSeats.size == 1 && nextState.currentBet >= round.currentBet) return endBettingRound()

        state = state.withCurrentActor(nextSeat)
        emit(GameEvent.TurnChanged(nextState.player.id, now()))
    }

    /**
     * Validates that the given player exists and is the current actor.
     * @throws IllegalArgumentException if player not found
     * @throws IllegalStateException if not player's turn
     */
    private fun requireCurrentActor(playerId: PlayerId): PlayerState {
        val playerState = state.table.seats
            .mapNotNull { it.playerState }
            .find { it.player.id == playerId }
            ?: throw IllegalArgumentException("Player not found")

        require(state.currentActor?.player?.id == playerId) {
            "Not ${playerState.player.name}'s turn"
        }

        return playerState
    }

    fun processAction(action: Action): GameState {
        val playerState = requireCurrentActor(action.playerId)

        (val currentBet, val minimumRaise) = state.bettingRound
            ?: throw IllegalStateException("No betting round in progress")

        require(bettingManager.validateAction(action, playerState, currentBet, state.effectivePot, minimumRaise)) {
            "Invalid action: $action. State: Bet=$currentBet, MinRaise=$minimumRaise, PlayerBet=${playerState.currentBet}, Chips=${playerState.chips}"
        }

        state = applyAction(action, playerState)
        emit(GameEvent.ActionTaken(action, now()))

        setNextActor()
        return state
    }

    /**
     * Applies a validated [action] by [playerState] and returns the new [GameState].
     *
     * The function changes the chips and the status of the player, and the current bet of the round.
     * It does not select the next player. The caller must call [setNextActor].
     *
     * A bet, a raise, or an all-in that is more than the current bet makes the other active players act again.
     * A short all-in does not lower the minimum raise.
     *
     * @throws IllegalStateException if [action] is a showdown action. Use [processShowdownAction] for these actions.
     */
    private fun applyAction(action: Action, playerState: PlayerState): GameState {
        var table = state.table
        var round = state.bettingRound!!

        when (action) {
            is Action.Fold -> {
                table = table.updatePlayerState(action.playerId) {
                    it.withStatus(PlayerStatus.FOLDED).markActed()
                }
            }

            is Action.Check -> {
                table = table.updatePlayerState(action.playerId) { it.markActed() }
            }

            is Action.Call -> {
                table = table.updatePlayerState(action.playerId) { it.commitChips(action.amount) }
            }

            is Action.Bet -> {
                table = table.updatePlayerState(action.playerId) { it.commitChips(action.amount) }
                round = round.copy(
                    currentBet = action.amount,
                    lastRaiseAmount = action.amount,
                    minimumRaise = action.amount,
                    lastAggressorId = action.playerId,
                )
                // Reset hasActed for other players
                table = resetOtherPlayersActed(table, action.playerId)
            }

            is Action.Raise -> {
                // The raise puts in the call plus the raise: the difference to the new total.
                table = table.updatePlayerState(action.playerId) { it.commitChips(action.totalBet - it.currentBet) }
                val raiseAmount = action.totalBet - round.currentBet
                round = round.copy(
                    currentBet = action.totalBet,
                    lastRaiseAmount = raiseAmount,
                    minimumRaise = raiseAmount,
                    lastAggressorId = action.playerId,
                )
                table = resetOtherPlayersActed(table, action.playerId)
            }

            is Action.AllIn -> {
                table = table.updatePlayerState(action.playerId) {
                    it.copy(
                        chips = 0.0,
                        currentBet = it.currentBet + action.amount,
                        totalBetThisRound = it.totalBetThisRound + action.amount,
                        status = PlayerStatus.ALL_IN,
                        hasActed = true,
                    )
                }
                val newBet = playerState.currentBet + action.amount
                if (newBet > round.currentBet) {
                    val raiseAmount = newBet - round.currentBet
                    round = round.copy(
                        currentBet = newBet,
                        // A short all-in does not lower the minimum raise.
                        minimumRaise = maxOf(raiseAmount, round.minimumRaise),
                        lastRaiseAmount = raiseAmount,
                        lastAggressorId = action.playerId,
                    )
                    table = resetOtherPlayersActed(table, action.playerId)
                }
            }

            is Action.PostBlind -> {
                // Already handled in postBlind()
            }

            is Action.Show, is Action.Muck, is Action.Collect -> {
                // Showdown actions are handled by processShowdownAction, not applyAction
                throw IllegalStateException("Showdown actions must use processShowdownAction")
            }
        }

        val newRound = round.copy(actions = round.actions + action)
        return state.withTable(table).withBettingRound(newRound).withLastAction(action)
    }

    /**
     * Clears [PlayerState.hasActed] for each [PlayerStatus.ACTIVE] player except [exceptPlayerId].
     *
     * Call this function after a bet or a raise. The other active players must then act again.
     *
     * @return a changed copy of [table].
     */
    private fun resetOtherPlayersActed(table: Table, exceptPlayerId: PlayerId): Table {
        var result = table
        for ((number, playerState) in table.occupiedSeats) {
            if (playerState?.player?.id != exceptPlayerId &&
                playerState?.status == PlayerStatus.ACTIVE
            ) {
                result = result.updateSeat(number) { s ->
                    s.updatePlayerState { it.copy(hasActed = false) }
                }
            }
        }
        return result
    }

    private fun endBettingRound() {
        // Collect bets into pot
        val playerBets = state.table.occupiedSeats
            .mapNotNull { it.playerState }
            .filter { it.totalBetThisRound > 0 }
            .associate { (val player, val totalBetThisRound) -> player.id to totalBetThisRound }

        val newPotManager = state.potManager.collectBets(playerBets)

        // Preserve last aggressor for showdown ordering (if this is the final round)
        val lastAggressor = state.bettingRound?.lastAggressorId

        // Reset player bets for next round
        state = state.withTable(state.table.mapPlayerStates { it.resetForNewRound() })
            .withPotManager(newPotManager)
            .withBettingRound(null)
            .withCurrentActor(null)
            .withShowdownAggressor(lastAggressor)

        // Recalculate rake after each post-flop street (no-flop-no-drop)
        if (state.phase != GamePhase.PRE_FLOP) {
            recalculateRake()
        }

        // Check if hand should continue
        val playersRemaining = state.table.getPlayersInHand()
        if (playersRemaining.size <= 1) {
            finishHand()
            return
        }

        // Advance to next phase
        advancePhase()
    }

    private fun advancePhase() {
        when (state.phase) {
            GamePhase.PRE_FLOP -> {
                if (usesCommunityCards) {
                    transitionTo(GamePhase.FLOP)
                    dealFlop()
                    startBettingRound(BettingRoundType.FLOP)
                } else {
                    finishHand()
                }
            }

            GamePhase.FLOP -> {
                transitionTo(GamePhase.TURN)
                dealTurn()
                startBettingRound(BettingRoundType.TURN)
            }

            GamePhase.TURN -> {
                transitionTo(GamePhase.RIVER)
                dealRiver()
                startBettingRound(BettingRoundType.RIVER)
            }

            GamePhase.RIVER -> {
                finishHand()
            }

            else -> {}
        }

        // Recalculate rake when entering any post-flop street so the UI
        // shows rake as soon as the flop is dealt, not after betting ends.
        if (state.phase !in NON_RAKED_PHASES) {
            recalculateRake()
        }
    }

    /**
     * Deals community cards, burns one card first, and emits the dealt cards' event.
     */
    private fun dealCommunityCards(count: Int) {
        (val updatedState, val cards) = cardDealer.dealCommunityCards(state, count = count, burnFirst = true)
        state = updatedState
        emit(GameEvent.CommunityCardsDealt(cards, now()))
    }

    private fun dealFlop() = dealCommunityCards(count = 3)

    private fun dealTurn() = dealCommunityCards(count = 1)

    private fun dealRiver() = dealCommunityCards(count = 1)

    private fun finishHand() {
        val playersInHand = state.table.getPlayersInHand()

        // If only one player remains, they win (no showdown needed)
        if (playersInHand.size <= 1) {
            awardPotToLastPlayer()
            return
        }

        // Multiple players - enter showdown reveal phase
        transitionTo(GamePhase.SHOWDOWN)

        // Initialize all players in hand with PENDING showdown status
        var table = state.table
        for (player in playersInHand) {
            table = table.updatePlayerState(player.player.id) {
                it.withShowdownStatus(ShowdownStatus.PENDING)
            }
        }
        state = state.withTable(table)

        // Determine first player to show and set them as actor
        val firstShowdownSeat = getFirstShowdownActorSeat()
        state = state.withCurrentActor(firstShowdownSeat)

        val actor = state.currentActor
        if (actor != null) {
            emit(GameEvent.TurnChanged(actor.player.id, now()))
        }
    }

    /**
     * Award pot when only one player remains (all others folded).
     * No showdown needed - winner doesn't have to show cards.
     */
    private fun awardPotToLastPlayer() {
        state = state.withPhase(GamePhase.SHOWDOWN)
        state.table.getPlayersInHand().firstOrNull()?.let { lastPlayer ->
            awardPotToWinner(lastPlayer, "Last player standing")
        }
    }

    /**
     * Determines the seat number of the first player who must act in showdown.
     *
     * Poker showdown order rules:
     * - If there was a bet/raise on the river: last aggressor shows first (they must show)
     * - If river was checked down: first active player left of dealer shows first
     */
    private fun getFirstShowdownActorSeat(): Int {
        val playersInHand = state.table.occupiedSeats
            .filter { it.playerState?.status in listOf(PlayerStatus.ACTIVE, PlayerStatus.ALL_IN) }
            .sortedBy { it.number }

        if (state.showdownAggressorId != null) {
            return playersInHand
                .firstOrNull { it.playerState?.player?.id == state.showdownAggressorId }
                ?.number
                ?: playersInHand.first().number
        }

        val dealerIndex = playersInHand.indexOfFirst { it.number == state.dealerSeatNumber }
        val firstToActIndex = (dealerIndex + 1) % playersInHand.size
        return playersInHand[firstToActIndex].number
    }

    /**
     * Returns seats with players who haven't yet acted in showdown (PENDING status).
     */
    private fun getPendingShowdownSeats() = state.table.occupiedSeats
        .filter { it.playerState?.showdownStatus == ShowdownStatus.PENDING }

    /**
     * Returns seats with players who have shown their cards in showdown.
     */
    private fun getShownShowdownSeats() = state.table.occupiedSeats
        .filter { it.playerState?.showdownStatus == ShowdownStatus.SHOWN }

    /**
     * Returns true if exactly one player remains pending and no one has shown.
     * This player has won without needing to reveal cards.
     */
    private fun isLastPlayerStanding(): Boolean = getPendingShowdownSeats().size == 1 && getShownShowdownSeats().isEmpty()

    /**
     * Advances the turn to the next showdown actor and emits TurnChanged event.
     */
    private fun advanceToNextShowdownActor() {
        val nextSeat = getNextShowdownActorSeat()
        state = state.withCurrentActor(nextSeat)
        nextSeat?.let { seat ->
            state.table.getSeat(seat)?.playerState?.let { actor ->
                emit(GameEvent.TurnChanged(actor.player.id, now()))
            }
        }
    }

    /**
     * Awards the entire pot to a single winner and completes the hand.
     */
    private fun awardPotToWinner(winner: PlayerState, handDescription: String) {
        val amount = state.totalPot - state.rake
        val winners = listOf(
            Winner(
                playerId = winner.player.id,
                amount = amount,
                handDescription = handDescription,
            ),
        )
        state = state.withWinners(winners)

        val table = state.table.updatePlayerState(winner.player.id) {
            it.withChips(it.chips + amount)
        }
        state = state.withTable(table).withPhase(GamePhase.HAND_COMPLETE)
        emit(GameEvent.HandComplete(winners, now()))
    }

    /**
     * Determines the next showdown actor seat after the current one.
     * Cycles clockwise through players who still have PENDING showdown status.
     */
    private fun getNextShowdownActorSeat(): Int? {
        val pendingPlayers = getPendingShowdownSeats()
            .map { it.number }
            .sorted()

        if (pendingPlayers.isEmpty()) return null

        val currentSeat = state.currentActorSeatNumber ?: return pendingPlayers.first()
        val currentIndex = pendingPlayers.indexOf(currentSeat)

        // Find next player clockwise who hasn't acted
        for (i in 1..pendingPlayers.size) {
            val nextIndex = (currentIndex + i) % pendingPlayers.size
            val candidate = pendingPlayers[nextIndex]
            if (candidate != currentSeat) {
                return candidate
            }
        }

        return null
    }

    /**
     * Process a showdown action (Show, Muck, or Collect).
     */
    fun processShowdownAction(action: Action): GameState {
        require(state.phase == GamePhase.SHOWDOWN) { "Not in showdown phase" }
        require(action is Action.Show || action is Action.Muck || action is Action.Collect) {
            "Invalid showdown action"
        }

        val playerState = requireCurrentActor(action.playerId)

        require(playerState.showdownStatus == ShowdownStatus.PENDING) {
            "Player has already acted in showdown"
        }

        // Check if this player is the last one standing (all others mucked)
        val isLastStanding = isLastPlayerStanding()

        // Validate action is allowed
        when (action) {
            is Action.Muck -> {
                val mustShow = state.showdownAggressorId == action.playerId
                require(!mustShow) { "Last aggressor must show cards when called" }
                require(!isLastStanding) { "Cannot muck when you've already won - use Show or Collect" }
            }

            is Action.Collect -> {
                require(isLastStanding) { "Can only collect when all others have mucked" }
            }

            else -> { /* Show is always valid */ }
        }

        // Handle Collect immediately - award pot without revealing
        if (action is Action.Collect) {
            state = state.withLastAction(action)
            emit(GameEvent.ActionTaken(action, now()))
            awardPotToLastShowdownPlayer(playerState)
            return state
        }

        // Apply Show or Muck (Collect was handled above with early return)
        val newStatus = when (action) {
            is Action.Show -> ShowdownStatus.SHOWN
            is Action.Muck -> ShowdownStatus.MUCKED
        }

        val table = state.table.updatePlayerState(action.playerId) {
            it.withShowdownStatus(newStatus)
        }
        state = state.withTable(table).withLastAction(action)
        emit(GameEvent.ActionTaken(action, now()))

        // Re-check after applying action
        if (getPendingShowdownSeats().isEmpty()) {
            // All players have acted - evaluate and complete
            completeShowdown()
        } else {
            // Move to next player (or give last standing player choice to show/collect)
            advanceToNextShowdownActor()
        }

        return state
    }

    /**
     * Awards pot to last remaining player in showdown when all others mucked.
     * Player wins without being required to show cards.
     */
    private fun awardPotToLastShowdownPlayer(winner: PlayerState) = awardPotToWinner(winner, "Others mucked")

    /**
     * Evaluates hands and awards pots after all showdown actions complete.
     */
    private fun completeShowdown() {
        val winners = deductRakeFromWinners(evaluateHands())
        state = state.withWinners(winners)

        // Award pots to winners
        var table = state.table
        for ((playerId, amount) in winners) {
            table = table.updatePlayerState(playerId) {
                it.withChips(it.chips + amount)
            }
        }

        state = state.withTable(table).withPhase(GamePhase.HAND_COMPLETE)
        emit(GameEvent.HandComplete(winners, now()))
    }

    /**
     * Recalculates the total rake from the current pot state.
     * No-op if no [rakeCalculator] is configured.
     */
    private fun recalculateRake() {
        val calc = rakeCalculator ?: return
        val totalRake = calc.calculateRake(state.potManager.pots).sum()
        state = state.withRake(totalRake)
    }

    /**
     * Deducts per-pot rake from winner amounts proportionally.
     *
     * Each pot's rake is distributed across winners of that pot based on their
     * share of the pot. For example, if a pot is 100 with 5 rake and two winners
     * splitting evenly, each winner's amount is reduced by 2.5.
     */
    private fun deductRakeFromWinners(winners: List<Winner>): List<Winner> {
        val calc = rakeCalculator ?: return winners
        val pots = state.potManager.pots
        if (pots.isEmpty()) return winners

        val rakeByPotIndex = calc.calculateRake(pots)

        // Accumulate rake by base pot type (main/side), summing across pots
        // that share the same type. This handles multiple side pots correctly.
        // TODO: Winner.potType doesn't distinguish between side pot 1 and side pot 2,
        //  so rake is distributed evenly across all "side" winners. Consider adding
        //  pot indices to Winner.potType for precise per-pot rake deduction.
        val rakeByPotType = mutableMapOf<String, ChipAmount>()
        pots.forEachIndexed { index, pot ->
            val potType = if (pot.isMain) "main" else "side"
            val rakeAmount = rakeByPotIndex.getOrElse(index) { 0.0 }
            rakeByPotType[potType] = (rakeByPotType[potType] ?: 0.0) + rakeAmount
        }

        val winnersPerPotType = winners.groupBy { it.potType.removeSuffix("-hi").removeSuffix("-lo") }

        return winners.map { winner ->
            val basePotType = winner.potType.removeSuffix("-hi").removeSuffix("-lo")
            val potRake = rakeByPotType[basePotType] ?: 0.0
            val shareCount = winnersPerPotType[basePotType]?.size ?: 1
            val rakeShare = potRake / shareCount
            winner.copy(amount = winner.amount - rakeShare)
        }
    }

    /**
     * Gets the current showdown request for the active player.
     */
    fun getShowdownRequest(): ShowdownRequest? {
        if (state.phase != GamePhase.SHOWDOWN) return null
        (val player, val showdownStatus) = state.currentActor ?: return null
        if (showdownStatus == ShowdownStatus.SHOWN) return null

        val isLastStanding = isLastPlayerStanding()
        val mustShow = state.showdownAggressorId == player.id
        val validActions = when {
            // Last player standing: can show (optional reveal) or collect (take pot without showing)
            isLastStanding -> setOf(ShowdownActionType.SHOW, ShowdownActionType.COLLECT)

            // Aggressor must show
            mustShow -> setOf(ShowdownActionType.SHOW)

            // Others can show or muck
            else -> setOf(ShowdownActionType.SHOW, ShowdownActionType.MUCK)
        }

        return ShowdownRequest(
            playerId = player.id,
            validActions = validActions,
            mustShow = mustShow,
            isLastPlayerStanding = isLastStanding,
        )
    }

    fun getActionRequest(): ActionRequest? {
        val actor = state.currentActor ?: return null
        (val currentBet, val minimumRaise) = state.bettingRound ?: return null

        return bettingManager.getValidActions(
            game = state,
            playerState = actor,
            currentBet = currentBet,
            potSize = state.effectivePot,
            minRaise = minimumRaise,
        )
    }

    companion object {
        /**
         * Builds a [PokerGame] from two independent axes: the [GameVariant]
         * sets the rules and the [LimitType] sets the betting structure. Any
         * variant pairs with any limit.
         *
         * @param variant The poker variant.
         * @param limitType The betting limit.
         * @param smallBlind The small blind amount.
         * @param bigBlind The big blind amount.
         * @param minDenomination The smallest chip amount.
         * @param ante The ante amount, or `null` for no ante.
         * @param rakeCalculator The rake calculator, or `null` for no rake.
         * @param maxRaises The maximum number of raises in a round, or `null`
         *   for unlimited.
         * @param clock The time source for the timestamps of the events. The default is [Clock.System].
         * @return A game that runs the variant under the chosen betting limit.
         */
        fun gameFor(
            variant: GameVariant,
            limitType: LimitType,
            smallBlind: ChipAmount,
            bigBlind: ChipAmount,
            minDenomination: ChipAmount,
            ante: ChipAmount? = null,
            rakeCalculator: RakeCalculator? = null,
            maxRaises: Int? = null,
            clock: Clock = Clock.System,
        ) = PokerGame(
            bettingStructure = bettingStructureFor(
                limitType = limitType,
                smallBlind = smallBlind,
                bigBlind = bigBlind,
                ante = ante,
                minDenomination = minDenomination,
                maxRaises = maxRaises,
            ),
            variantStrategy = strategyFor(variant),
            rakeCalculator = rakeCalculator,
            clock = clock,
        )

        /** Phases where rake should not be calculated (pre-flop = no-flop-no-drop). */
        private val NON_RAKED_PHASES = setOf(
            GamePhase.PRE_FLOP,
            GamePhase.WAITING,
            GamePhase.HAND_COMPLETE,
        )
    }
}

fun PokerGame.gameEvents(): Flow<GameEvent> = callbackFlow {
    val listener: (GameEvent) -> Unit = { trySend(it) }
    addEventListener(listener)
    awaitClose { removeEventListener(listener) }
}
