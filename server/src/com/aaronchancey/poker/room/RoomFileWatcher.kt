package com.aaronchancey.poker.room

import com.aaronchancey.poker.persistence.PersistenceManager
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RoomFileWatcher(
    private val persistenceManager: PersistenceManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val pollInterval: Duration = 5.seconds,
) {
    private val previousFiles = ConcurrentHashMap<String, Long>()

    val roomFileChange: SharedFlow<RoomFileEvent>
        field = MutableSharedFlow<RoomFileEvent>(replay = 0)

    fun start() {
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
                delay(pollInterval)
            }
        }
    }

    /**
     * Compares the files on disk against the timestamps seen last and emits one
     * [RoomFileEvent] per change.
     *
     * [start] calls this on a loop.
     */
    private suspend fun checkFiles() {
        val files = persistenceManager.getAllRoomFiles()

        // 1. Check for new or modified files
        files.forEach { file ->
            when {
                previousFiles.containsKey(file.nameWithoutExtension) -> {
                    previousFiles[file.nameWithoutExtension]?.let { previousFile ->
                        previousFiles[file.nameWithoutExtension] = file.lastModified()
                        if (previousFile < file.lastModified()) {
                            roomFileChange.emit(
                                RoomFileEvent.ModifiedRoomFile(
                                    roomId = file.nameWithoutExtension,
                                    lastModified = file.lastModified(),
                                ),
                            )
                        }
                    }
                }

                previousFiles.containsKey(file.nameWithoutExtension).not() -> {
                    previousFiles[file.nameWithoutExtension] = file.lastModified()
                    roomFileChange.emit(
                        RoomFileEvent.NewRoomFile(
                            roomId = file.nameWithoutExtension,
                            lastModified = file.lastModified(),
                        ),
                    )
                }
            }
        }
        val filenames = files.map { it.nameWithoutExtension }
        previousFiles.forEach { file ->
            if ((file.key in filenames).not()) {
                roomFileChange.emit(RoomFileEvent.DeletedRoomFile(roomId = file.key))
                previousFiles.remove(file.key)
            }
        }
    }

    fun markSaved(roomId: String, lastModified: Long) {
        previousFiles[roomId] = lastModified
    }

    fun stop() {
        scope.cancel()
    }
}

sealed interface RoomFileEvent {
    val roomId: String
    data class NewRoomFile(override val roomId: String, val lastModified: Long) : RoomFileEvent
    data class ModifiedRoomFile(override val roomId: String, val lastModified: Long) : RoomFileEvent
    data class DeletedRoomFile(override val roomId: String) : RoomFileEvent
}
