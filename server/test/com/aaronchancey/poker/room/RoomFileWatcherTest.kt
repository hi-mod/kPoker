package com.aaronchancey.poker.room

import com.aaronchancey.poker.persistence.FilePersistenceManager
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tests the detection half of the room file sync.
 *
 * [RoomFileWatcher] compares the files on disk against the timestamps it saw
 * last and emits one [RoomFileEvent] per change. Each test runs the real poll
 * loop, but with a short [pollInterval] on the test scheduler. Virtual time
 * drives each pass, so no test waits in real time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomFileWatcherTest {

    private val pollInterval = 10.milliseconds

    private lateinit var tempDir: File
    private lateinit var persistenceManager: FilePersistenceManager

    @Before
    fun setup() {
        tempDir = Files.createTempDirectory("poker-watcher-test").toFile()
        persistenceManager = FilePersistenceManager(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    /** Writes a room file. The watcher reads only the name and the timestamp. */
    private fun writeRoomFile(roomId: String): File {
        val file = File(tempDir, "$roomId.json")
        file.writeText("{}")
        return file
    }

    @Test
    fun `new file emits NewRoomFile`() = runTest {
        val watcher = RoomFileWatcher(persistenceManager, backgroundScope, pollInterval)
        val events = mutableListOf<RoomFileEvent>()
        backgroundScope.launch { watcher.roomFileChange.collect { events += it } }
        runCurrent() // The collector subscribes before the first poll.

        writeRoomFile("room-a")
        watcher.start()
        runCurrent() // The first poll runs at once.

        assertEquals(1, events.size)
        val event = events.single()
        assertTrue(event is RoomFileEvent.NewRoomFile, "A fresh file must emit NewRoomFile.")
        assertEquals("room-a", event.roomId)
    }

    @Test
    fun `later write emits ModifiedRoomFile`() = runTest {
        val watcher = RoomFileWatcher(persistenceManager, backgroundScope, pollInterval)
        val events = mutableListOf<RoomFileEvent>()
        backgroundScope.launch { watcher.roomFileChange.collect { events += it } }
        runCurrent()

        val file = writeRoomFile("room-b")
        watcher.start()
        runCurrent() // The first poll records the file as new.

        file.writeText("{ }")
        file.setLastModified(file.lastModified() + 5000)
        advanceTimeBy(pollInterval + 1.milliseconds) // The next poll sees the newer time.
        runCurrent()

        val modified = events.filterIsInstance<RoomFileEvent.ModifiedRoomFile>()
        assertEquals(1, modified.size, "A newer time must emit one ModifiedRoomFile.")
        assertEquals("room-b", modified.single().roomId)
    }

    @Test
    fun `deleted file emits DeletedRoomFile`() = runTest {
        val watcher = RoomFileWatcher(persistenceManager, backgroundScope, pollInterval)
        val events = mutableListOf<RoomFileEvent>()
        backgroundScope.launch { watcher.roomFileChange.collect { events += it } }
        runCurrent()

        val file = writeRoomFile("room-c")
        watcher.start()
        runCurrent() // The first poll records the file.

        assertTrue(file.delete())
        advanceTimeBy(pollInterval + 1.milliseconds) // The next poll sees the file gone.
        runCurrent()

        val deleted = events.filterIsInstance<RoomFileEvent.DeletedRoomFile>()
        assertEquals(1, deleted.size, "A removed file must emit one DeletedRoomFile.")
        assertEquals("room-c", deleted.single().roomId)
    }

    @Test
    fun `markSaved suppresses a reload of our own write`() = runTest {
        val watcher = RoomFileWatcher(persistenceManager, backgroundScope, pollInterval)
        val events = mutableListOf<RoomFileEvent>()
        backgroundScope.launch { watcher.roomFileChange.collect { events += it } }
        runCurrent()

        val file = writeRoomFile("room-d")
        // The lobby saves a room, then records the timestamp it wrote.
        watcher.markSaved("room-d", file.lastModified())

        watcher.start()
        runCurrent()

        assertTrue(events.none { it.roomId == "room-d" }, "A self-save must not emit an event.")
    }
}
