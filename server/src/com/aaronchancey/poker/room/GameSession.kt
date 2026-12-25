package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GamePhase
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.game.PokerGame
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import com.aaronchancey.poker.kpoker.history.Recorder.handHistories
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerId
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.Seat
import com.aaronchancey.poker.kpoker.player.Table
import com.aaronchancey.poker.kpoker.rake.PercentageRakeCalculator
import com.aaronchancey.poker.kpoker.rake.RakeCalculator
import com.aaronchancey.poker.kpoker.visibility.StandardVisibility
import com.aaronchancey.poker.kpoker.visibility.VisibilityService
import com.aaronchancey.poker.persistence.HandHistoryStore
import com.aaronchancey.poker.persistence.RoomStateData
import com.aaronchancey.poker.shared.message.RoomInfo
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Server-side room that manages a poker game instance.
 *
 * Responsibilities:
 * - Game lifecycle (wraps PokerGame)
 * - Spectator management
 * - Seat reservations (via SeatManager)
 * - Visibility filtering (via VisibilityService)
 * - Broadcasting state to connected clients
 */
class GameSession(
    val config: RoomConfig,
    private val connectionManager: ConnectionManager,
    private val clock: Clock,
    private val handHistoryStore: HandHistoryStore,
    private val visibilityService: VisibilityService = StandardVisibility(),
    private val initialGameState: GameState? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
) {
    private val mutex = Mutex()
    private val spectators = mutableMapOf<PlayerId, RoomParticipant.Spectator>()
    private val seatManager = SeatManager(config.maxPlayers, config.reservationDurationMs)
    private val game: PokerGame = createGame().apply {
        if (initialGameState != null) {
            restoreState(initialGameState)
        } else {
            initialize(Table.create(config.roomId, config.roomName, config.maxPlayers))
        }
    }
    private val gameEvents by lazy {
        callbackFlow {
            val listener: (GameEvent) -> Unit = { event ->
                trySend(
                    EventBroadcast(
                        event = event,
                        state = game.currentState,
                        actionRequest = game.getActionRequest(),
                        showdownRequest = game.getShowdownRequest(),
                    ),
                )
            }
            game.addEventListener(listener)
            awaitClose { game.removeEventListener(listener) }
        }.buffer(Channel.UNLIMITED)
    }
    private val sharedEvents = gameEvents.shareIn(scope, SharingStarted.Eagerly)
    private val listenerJob: Job by lazy {
        scope.launch {
            sharedEvents.collect { (val event, val state, val actionRequest1 = actionRequest, val showdownRequest1 = showdownRequest) ->
                try {
                    connectionManager.broadcast(config.roomId, ServerMessage.GameEventOccurred(event))
                    broadcastVisibleGameState()

                    when (event) {
                        is GameEvent.TurnChanged -> {
                            // In showdown phase, send ShowdownRequired. If not, send ActionRequired.
                            if (state.phase == GamePhase.SHOWDOWN) {
                                showdownRequest1?.let { showdownRequest ->
                                    connectionManager.sendTo(config.roomId, event.playerId, ServerMessage.ShowdownRequired(showdownRequest))
                                }
                            } else {
                                actionRequest1?.let { actionRequest ->
                                    connectionManager.sendTo(config.roomId, event.playerId, ServerMessage.ActionRequired(actionRequest))
                                }
                            }
                        }
                        is GameEvent.HandComplete -> {
                            delay(5.seconds)
                            startHandIfReady()
                        }
                        else -> Unit
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
    private val recorderJob by lazy {
        scope.launch {
            sharedEvents.map { it.event }.handHistories().collect { history -> handHistoryStore.appendHistory(config.roomId, history) }
        }
    }

    val spectatorCount: Int get() = spectators.size
    val playerCount: Int get() = game.currentState.table.playerCount

    val participants: List<RoomParticipant>
        get() = spectators.values.toList() +
            game.currentState.table.occupiedSeats.mapNotNull { (val number, val playerState) ->
                playerState?.let { (val player, val chips) ->
                    RoomParticipant.SeatedPlayer(player, number, chips)
                }
            }

    /** Secondary constructor for backwards compatibility. */
    constructor(
        roomId: String,
        roomName: String,
        minDenomination: ChipAmount = 0.1,
        maxPlayers: Int = 9,
        smallBlind: ChipAmount = 1.0,
        bigBlind: ChipAmount = 2.0,
        ante: ChipAmount = 1.0,
        minBuyIn: ChipAmount = 40.0,
        maxBuyIn: ChipAmount = 200.0,
        variant: GameVariant,
        limitType: LimitType,
        connectionManager: ConnectionManager,
        handHistoryStore: HandHistoryStore,
        clock: Clock,
        initialGameState: GameState? = null,
        scope: CoroutineScope = CoroutineScope(Dispatchers.Default),
    ) : this(
        config = RoomConfig(
            roomId = roomId,
            roomName = roomName,
            maxPlayers = maxPlayers,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            ante = ante,
            minBuyIn = minBuyIn,
            maxBuyIn = maxBuyIn,
            minDenomination = minDenomination,
            variant = variant,
            limitType = limitType,
        ),
        connectionManager = connectionManager,
        initialGameState = initialGameState,
        scope = scope,
        clock = clock,
        handHistoryStore = handHistoryStore,
    )

    /**
     * Starts event broadcasting. Call this one time after construction.
     * Later calls do nothing, because [listenerJob] starts only on first access.
     */
    fun start() {
        listenerJob
        recorderJob
    }

    fun stop() {
        listenerJob.cancel()
        recorderJob.cancel()
    }

    // === Spectator Management ===

    suspend fun joinAsSpectator(player: Player): Result<Unit> = mutex.withLock {
        when {
            !config.allowSpectators -> Result.failure(IllegalStateException("Spectators not allowed"))

            spectators.size >= config.maxSpectators -> Result.failure(IllegalStateException("Spectator limit reached"))

            isPlayerInRoom(player.id) -> Result.failure(IllegalStateException("Player already in room"))

            else -> {
                spectators[player.id] = RoomParticipant.Spectator(player)
                Result.success(Unit)
            }
        }
    }

    fun isPlayerInRoom(playerId: PlayerId): Boolean = spectators.containsKey(playerId) || game.currentState.table.getPlayerSeat(playerId) != null

    // === Seat Reservations ===

    suspend fun getAvailableSeats(currentTime: Long = System.currentTimeMillis()): List<Int> = mutex.withLock {
        seatManager.getAvailableSeats(game.currentState.table, currentTime)
    }

    suspend fun getSeatInfo(currentTime: Long = System.currentTimeMillis()): List<SeatInfo> = mutex.withLock {
        seatManager.getSeatInfo(game.currentState.table, currentTime)
    }

    suspend fun reserveSeat(playerId: PlayerId, seatNumber: Int, currentTime: Long = System.currentTimeMillis()): SeatSelectionResult = mutex.withLock {
        when {
            !isPlayerInRoom(playerId) -> SeatSelectionResult.PlayerNotInRoom(playerId)

            game.currentState.table.getPlayerSeat(playerId) != null ->
                SeatSelectionResult.AlreadySeated(game.currentState.table.getPlayerSeat(playerId)!!.number)

            else -> seatManager.reserveSeat(seatNumber, playerId, game.currentState.table, currentTime)
        }
    }

    // === Seating ===

    suspend fun seatPlayer(
        playerId: PlayerId,
        playerName: String,
        seatNumber: Int,
        buyIn: ChipAmount,
        currentTime: Long = System.currentTimeMillis(),
    ): Result<Unit> = mutex.withLock {
        try {
            if (buyIn < config.minBuyIn) {
                return@withLock Result.failure(IllegalArgumentException("Buy-in below minimum: ${config.minBuyIn}"))
            }
            val actualBuyIn = minOf(buyIn, config.maxBuyIn)

            val seat = game.currentState.table.getSeat(seatNumber)
            if (seat?.isOccupied == true) {
                return@withLock Result.failure(IllegalStateException("Seat occupied"))
            }

            val hasReservation = seatManager.hasReservation(seatNumber, playerId, currentTime)
            val seatInfo = seatManager.getSeatInfo(game.currentState.table, currentTime).find { it.number == seatNumber }
            if (seatInfo?.status == SeatStatus.RESERVED && !hasReservation) {
                return@withLock Result.failure(IllegalStateException("Seat reserved by another player"))
            }

            spectators.remove(playerId)
            seatManager.consumeReservation(seatNumber, playerId)

            val player = Player(playerId, playerName)
            val newTable = game.currentState.table.sitPlayer(seatNumber, PlayerState(player, actualBuyIn))
            game.updateTable(newTable)

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun standPlayer(playerId: PlayerId): Result<ChipAmount> = mutex.withLock {
        try {
            val seat = game.currentState.table.getPlayerSeat(playerId)
                ?: return@withLock Result.failure(IllegalStateException("Player not seated"))

            val chips = seat.playerState?.chips ?: 0.0
            val player = seat.playerState?.player

            // If a hand is in progress, properly fold the player first so the
            // game flow detects last-player-standing and completes the hand.
            game.removePlayerMidHand(playerId)

            game.updateTable(game.currentState.table.standPlayer(playerId))
            seatManager.cancelReservation(playerId)

            if (player != null && config.allowSpectators) {
                spectators[playerId] = RoomParticipant.Spectator(player)
            }

            Result.success(chips)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // === Sit-Out ===

    suspend fun toggleSitOut(playerId: PlayerId): Result<Boolean> {
        val isSittingOut = mutex.withLock {
            try {
                val result = game.toggleSitOut(playerId)
                broadcastVisibleGameState()
                Result.success(result)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        // If the player sat back in, check if we can start a hand now
        if (isSittingOut.getOrNull() == false) {
            startHandIfReady()
        }

        return isSittingOut
    }

    // === Game Operations ===

    suspend fun performAction(playerId: PlayerId, action: Action): Result<Unit> = mutex.withLock {
        try {
            require(action.playerId == playerId) { "Action playerId mismatch" }

            // Route to appropriate handler based on action type
            when (action) {
                is Action.Show, is Action.Muck, is Action.Collect -> game.processShowdownAction(action)
                else -> {
                    game.processAction(action)
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startHandIfReady(): Boolean = mutex.withLock {
        !game.currentState.isHandInProgress && try {
            game.startHand()
            true
        } catch (_: IllegalArgumentException) {
            // Not enough eligible players (e.g., after sitOutNextHand converts)
            false
        }
        // Not enough eligible players (e.g., after sitOutNextHand converts)
    }

    // === Broadcasting ===

    suspend fun broadcastVisibleGameState() {
        val fullState = game.currentState
        val actionRequest = game.getActionRequest()
        val showdownRequest = game.getShowdownRequest()
        connectionManager.getConnections(config.roomId).forEach { connection ->
            val visibleState = if (isPlayerSeated(connection.playerId)) {
                visibilityService.getVisibleState(fullState, connection.playerId)
            } else {
                visibilityService.getSpectatorView(fullState)
            }
            connectionManager.sendTo(
                roomId = config.roomId,
                playerId = connection.playerId,
                message = ServerMessage.GameStateUpdate(
                    state = visibleState,
                    actionRequest = actionRequest,
                    showdownRequest = showdownRequest,
                ),
            )
        }
    }

    // === Query Methods ===

    fun isPlayerSeated(playerId: PlayerId): Boolean = game.currentState.table.getPlayerSeat(playerId) != null

    fun getPlayerSeat(playerId: PlayerId): Seat? = game.currentState.table.getPlayerSeat(playerId)

    fun getGameState(): GameState = game.currentState

    fun getActionRequest(): ActionRequest? = game.getActionRequest()

    fun getShowdownRequest(): ShowdownRequest? = game.getShowdownRequest()

    fun addGameEventListener(listener: (GameEvent) -> Unit) = game.addEventListener(listener)

    // === Info Methods ===

    fun getRoomInfo(): RoomInfo = RoomInfo(
        roomId = config.roomId,
        roomName = config.roomName,
        maxPlayers = config.maxPlayers,
        smallBlind = config.smallBlind,
        bigBlind = config.bigBlind,
        minBuyIn = config.minBuyIn,
        maxBuyIn = config.maxBuyIn,
        playerCount = playerCount,
        variant = config.variant,
        limitType = config.limitType,
    )

    fun getRoomStateData(): RoomStateData = RoomStateData(
        roomId = config.roomId,
        roomName = config.roomName,
        maxPlayers = config.maxPlayers,
        smallBlind = config.smallBlind,
        bigBlind = config.bigBlind,
        ante = config.ante,
        minBuyIn = config.minBuyIn,
        maxBuyIn = config.maxBuyIn,
        variant = config.variant,
        gameState = game.currentState,
        minDenomination = config.minDenomination,
        limitType = config.limitType,
    )

    private fun createRakeCalculator(): RakeCalculator? = if (config.rakePercent > 0.0) {
        PercentageRakeCalculator(config.rakePercent, config.rakeCap, config.minDenomination)
    } else {
        null
    }

    private fun createGame() = gameFor(
        variant = config.variant,
        limitType = config.limitType,
        smallBlind = config.smallBlind,
        bigBlind = config.bigBlind,
        ante = config.ante,
        minDenomination = config.minDenomination,
        rakeCalculator = createRakeCalculator(),
        maxRaises = config.maxRaises,
        clock = clock,
    )
}
