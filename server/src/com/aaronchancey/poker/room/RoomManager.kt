package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.persistence.PersistenceManager
import com.aaronchancey.poker.persistence.RoomStateData
import com.aaronchancey.poker.shared.message.RoomInfo
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RoomManager(
    private val connectionManager: ConnectionManager,
    private val persistenceManager: PersistenceManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
) {
    private val rooms = ConcurrentHashMap<String, GameSession>()
    private val roomFileTimestamps = ConcurrentHashMap<String, Long>()

    private val managementMutex = Mutex()
    private val started = AtomicBoolean(false)

    /**
     * Restores saved rooms, then starts the room monitor and the file watcher.
     *
     * Call this one time after construction. Later calls do nothing. The monitor
     * and the watcher run on the injected [scope], so a test can supply a scope
     * it controls, or skip [start] to keep the manager inert.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        restoreRooms()
        startRoomMonitor()
        startFileWatcher()
    }

    private fun startRoomMonitor() {
        scope.launch {
            while (isActive) {
                try {
                    managementMutex.withLock {
                        GameVariant.entries.forEach { variant ->
                            RoomPolicy.allowedLimits(variant).forEach { limitType ->
                                manageVariantCapacity(variant, limitType)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) {
                        ensureActive()
                    }
                    println("Error in room monitor: ${e.message}")
                    e.printStackTrace()
                }
                delay(10.seconds)
            }
        }
    }

    private fun manageVariantCapacity(variant: GameVariant, limitType: LimitType) {
        val variantRooms = rooms.values.filter { it.config.variant == variant && it.config.limitType == limitType }

        // 1. Ensure Capacity: If no rooms or all are full, create one
        // We consider a room "full" if it has reached maxPlayers.
        // We want at least one room where a player can sit.
        val availableRooms = variantRooms.filter { it.getRoomInfo().playerCount < it.config.maxPlayers }
        if (availableRooms.isEmpty()) {
            createAutoRoom(variant, limitType)
        }

        // 2. Garbage Collection: If > 1 empty room, remove extras
        // An "empty" room has 0 players.
        val emptyRooms = variantRooms.filter { it.getRoomInfo().playerCount == 0 }
        if (emptyRooms.size > 1) {
            // Keep the one created most recently (or just arbitrary), remove others.
            // rooms is a map, order isn't guaranteed, but we can just drop(1).
            // Let's sort by roomId to be deterministic
            val roomsToRemove = emptyRooms.sortedBy { it.config.roomId }.drop(1)
            roomsToRemove.forEach { room ->
                println("Garbage collecting empty room: ${room.config.roomName} (${room.config.roomId})")
                removeRoom(room.config.roomId)
            }
        }
    }

    private fun createAutoRoom(variant: GameVariant, limitType: LimitType) {
        val uuid = Uuid.random().toString()
        val shortId = uuid.take(8)
        val roomId = "${variant.name.lowercase().replace("_", "-")}-$shortId"
        val roomName = "${variant.gameMetaData.name} $shortId"

        println("Auto-creating room: $roomName")
        createRoom(
            roomId = roomId,
            roomName = roomName,
            variant = variant,
            limitType = limitType,
            // Use defaults for blinds/buyins defined in createRoom
        )
    }

    private fun configureRoom(room: GameSession) {
        room.addGameEventListener { event ->
            if (event !is GameEvent.ChatMessage) {
                saveRoom(room.config.roomId)
            }
        }
        room.start()
    }

    private fun constructRoom(data: RoomStateData): GameSession {
        val room = GameSession(
            roomId = data.roomId,
            roomName = data.roomName,
            minDenomination = data.minDenomination,
            maxPlayers = data.maxPlayers,
            smallBlind = data.smallBlind,
            bigBlind = data.bigBlind,
            ante = data.ante,
            minBuyIn = data.minBuyIn,
            maxBuyIn = data.maxBuyIn,
            variant = data.variant,
            connectionManager = connectionManager,
            initialGameState = data.gameState,
            limitType = data.limitType,
        )
        configureRoom(room)
        return room
    }

    private fun restoreRooms() {
        val loadedRooms = persistenceManager.loadRooms()
        loadedRooms.forEach { data ->
            val room = constructRoom(data)
            rooms[data.roomId] = room

            // Initialize timestamp
            val file = persistenceManager.getRoomFile(data.roomId)
            if (file.exists()) {
                roomFileTimestamps[data.roomId] = file.lastModified()
            }
        }
        println("Restored ${rooms.size} rooms.")
    }

    private fun startFileWatcher() {
        scope.launch {
            while (isActive) {
                try {
                    checkFiles()
                } catch (e: Exception) {
                    if (e is CancellationException) {
                        ensureActive()
                    }
                    println("Error in file watcher: ${e.message}")
                    e.printStackTrace()
                }
                delay(5000.milliseconds) // Check every 5 seconds
            }
        }
    }

    internal suspend fun checkFiles() {
        val files = persistenceManager.getAllRoomFiles()
        val fileRoomIds = files.map { it.nameWithoutExtension }.toSet()

        // 1. Check for new or modified files
        files.forEach { file ->
            val roomId = file.nameWithoutExtension
            val lastMod = file.lastModified()
            val knownTimestamp = roomFileTimestamps[roomId]

            if (!rooms.containsKey(roomId)) {
                // New room found
                println("Found new room file: $roomId")
                loadRoomFromFile(roomId)
                roomFileTimestamps[roomId] = lastMod
            } else if (knownTimestamp != null && lastMod > knownTimestamp) {
                // Modified file found
                println("Detected external modification for room: $roomId")
                loadRoomFromFile(roomId) // This will overwrite current room state and disconnect players
                roomFileTimestamps[roomId] = lastMod
            } else if (knownTimestamp == null) {
                // Existing room but first time we see timestamp (shouldn't happen often if restoreRooms works)
                roomFileTimestamps[roomId] = lastMod
            }
        }

        // 2. Check for deleted files
        // We iterate over a copy of keys to avoid concurrent modification issues
        rooms.keys.toList().forEach { roomId ->
            if (!fileRoomIds.contains(roomId)) {
                println("Room file deleted for: $roomId. Removing room.")

                // Disconnect players
                val connections = connectionManager.getConnections(roomId)
                connections.forEach {
                    try {
                        it.session.close(CloseReason(CloseReason.Codes.GOING_AWAY, "Room deleted"))
                    } catch (_: Exception) {
                        currentCoroutineContext().ensureActive()
                        // Ignore
                    }
                }

                rooms.remove(roomId)
                roomFileTimestamps.remove(roomId)
            }
        }
    }

    private suspend fun loadRoomFromFile(roomId: String) {
        val data = persistenceManager.loadRoom(roomId) ?: return

        // Notify/Disconnect existing players if any
        if (rooms.containsKey(roomId)) {
            val connections = connectionManager.getConnections(roomId)
            connections.forEach {
                try {
                    it.session.close(CloseReason(CloseReason.Codes.SERVICE_RESTART, "Room reloaded"))
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    // Ignore
                }
            }
        }

        val newRoom = constructRoom(data)
        rooms[roomId] = newRoom
    }

    fun saveAllRooms() {
        rooms.values.forEach { room ->
            saveRoom(room.config.roomId)
        }
    }

    fun saveRoom(roomId: String) {
        val room = rooms[roomId] ?: return
        persistenceManager.saveRoom(room.getRoomStateData())

        // Update timestamp so we don't reload our own save
        val file = persistenceManager.getRoomFile(roomId)
        if (file.exists()) {
            roomFileTimestamps[roomId] = file.lastModified()
        }
    }

    fun createRoom(
        roomId: String,
        roomName: String,
        maxPlayers: Int = 9,
        smallBlind: ChipAmount = 1.0,
        bigBlind: ChipAmount = 2.0,
        minBuyIn: ChipAmount = 40.0,
        maxBuyIn: ChipAmount = 200.0,
        minDenomination: ChipAmount = 1.0,
        variant: GameVariant = GameVariant.TEXAS_HOLDEM,
        limitType: LimitType = LimitType.FIXED_LIMIT,
    ): GameSession {
        require(RoomPolicy.isAllowed(variant, limitType)) {
            "${variant.gameMetaData.name} is not offered as $limitType."
        }

        val room = GameSession(
            roomId = roomId,
            roomName = roomName,
            minDenomination = minDenomination,
            maxPlayers = maxPlayers,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            minBuyIn = minBuyIn,
            maxBuyIn = maxBuyIn,
            variant = variant,
            limitType = limitType,
            connectionManager = connectionManager,
        )
        configureRoom(room)
        rooms[roomId] = room
        saveRoom(roomId)
        return room
    }

    fun getRoom(roomId: String): GameSession? = rooms[roomId]

    fun listRooms(): List<RoomInfo> = rooms.values.map { it.getRoomInfo() }

    fun removeRoom(roomId: String) {
        rooms.remove(roomId)
        persistenceManager.deleteRoom(roomId)
        roomFileTimestamps.remove(roomId)
    }

    fun roomExists(roomId: String): Boolean = rooms.containsKey(roomId)
}
