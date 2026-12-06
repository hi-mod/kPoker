package com.aaronchancey.poker.room

import com.aaronchancey.poker.persistence.PersistenceManager
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Reconciles the live room set with the room files on disk.
 *
 * [RoomFileWatcher] detects a file change and emits a [RoomFileEvent]. This
 * class decides what the change means. It reloads or evicts the room in
 * [lobby], and it disconnects the players that the change affects. The
 * disconnect is the reason this logic has its own class. The name states the
 * side effect that a name like "Manager" hides.
 */
class RoomFileSync(
    private val roomFileWatcher: RoomFileWatcher,
    private val lobby: Lobby,
    private val connectionManager: ConnectionManager,
    private val persistenceManager: PersistenceManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
) {
    /**
     * Starts the event collector, then the watcher.
     *
     * Call this one time after construction. The collector subscribes before
     * the watcher starts, so the first poll cannot emit an event before a
     * collector exists to receive it. The collector runs on the injected
     * [scope], so a test can supply a scope it controls.
     */
    fun start() {
        scope.launch {
            roomFileWatcher.roomFileChange.collect { event -> handle(event) }
        }
        roomFileWatcher.start()
    }

    /**
     * Applies one [RoomFileEvent] to the lobby.
     *
     * The collector in [start] calls this for each event.
     */
    private suspend fun handle(event: RoomFileEvent) {
        when (event) {
            is RoomFileEvent.DeletedRoomFile -> onRoomFileDeleted(event.roomId)
            is RoomFileEvent.ModifiedRoomFile,
            is RoomFileEvent.NewRoomFile,
            -> onRoomFileLoaded(event.roomId)
        }
    }

    fun stop() {
        roomFileWatcher.stop()
        scope.cancel()
    }

    private suspend fun onRoomFileLoaded(roomId: String) {
        val data = persistenceManager.loadRoom(roomId) ?: return
        if (lobby.roomExists(roomId)) {
            disconnectPlayers(
                roomId = roomId,
                code = CloseReason.Codes.SERVICE_RESTART,
                message = "Room reloaded",
            )
        }
        lobby.place(data)
    }

    private suspend fun onRoomFileDeleted(roomId: String) {
        println("Room file deleted: $roomId. Removing room.")
        disconnectPlayers(
            roomId = roomId,
            code = CloseReason.Codes.GOING_AWAY,
            message = "Room deleted",
        )
        lobby.evict(roomId)
    }

    private suspend fun disconnectPlayers(
        roomId: String,
        code: CloseReason.Codes,
        message: String,
    ) {
        connectionManager.getConnections(roomId).forEach { connection ->
            try {
                connection.session.close(CloseReason(code, message))
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
            }
        }
    }
}
