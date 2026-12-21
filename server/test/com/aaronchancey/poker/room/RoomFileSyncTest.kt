package com.aaronchancey.poker.room

import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.ws.ConnectionManager
import com.aaronchancey.poker.ws.PlayerConnection
import io.ktor.server.websocket.WebSocketServerSession
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tests the reaction half of the room file sync.
 *
 * [RoomFileSync] turns one [RoomFileEvent] into a change on the [Lobby]. It
 * reloads or evicts the room, and it disconnects the players that the change
 * affects. Each test sets the disk state, then starts the sync with a short
 * poll interval on the test scheduler. The first poll detects the change, so
 * one [runCurrent] drives the whole reaction without a real wait.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomFileSyncTest {

    private val pollInterval = 10.milliseconds

    private lateinit var tempDir: File
    private lateinit var persistenceManager: FilePersistenceManager
    private lateinit var connectionManager: ConnectionManager
    private lateinit var lobby: Lobby
    private lateinit var sync: RoomFileSync

    @Before
    fun setup() {
        tempDir = Files.createTempDirectory("poker-sync-test").toFile()
        persistenceManager = FilePersistenceManager(tempDir)
        connectionManager = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    /** Wires a lobby and a sync that share one watcher on the test [scope]. */
    private fun wire(scope: CoroutineScope) {
        val watcher = RoomFileWatcher(persistenceManager, scope, pollInterval)
        lobby = Lobby(
            connectionManager = connectionManager,
            persistenceManager = persistenceManager,
            handHistoryStore = persistenceManager,
            roomFileWatcher = watcher,
            clock = Clock.System,
            scope = scope,
        )
        sync = RoomFileSync(watcher, lobby, connectionManager, persistenceManager, scope)
    }

    private fun mockConnection(roomId: String) {
        val connection = PlayerConnection("player-1", "Player 1", mockk<WebSocketServerSession>(relaxed = true))
        every { connectionManager.getConnections(roomId) } returns listOf(connection)
    }

    @Test
    fun `modified file reloads the room and disconnects players`() = runTest {
        wire(backgroundScope)
        val roomId = "sync-room"
        lobby.createRoom(roomId, "Original Name")
        mockConnection(roomId)

        // Change the file the way an external edit would.
        val file = File(tempDir, "$roomId.json")
        file.writeText(file.readText().replace("Original Name", "Modified Name"))
        file.setLastModified(file.lastModified() + 5000)

        sync.start()
        runCurrent()

        val room = lobby.getRoom(roomId)
        assertNotNull(room, "The room must still exist after a reload.")
        assertEquals("Modified Name", room.getRoomInfo().roomName)
        verify { connectionManager.getConnections(roomId) }
    }

    @Test
    fun `new file for an unknown room adds it without disconnecting`() = runTest {
        wire(backgroundScope)
        val roomId = "external-room"
        File(tempDir, "$roomId.json").writeText(roomJson(roomId, "External Room"))

        sync.start()
        runCurrent()

        val room = lobby.getRoom(roomId)
        assertNotNull(room, "A new file must add the room.")
        assertEquals("External Room", room.getRoomInfo().roomName)
        verify(exactly = 0) { connectionManager.getConnections(roomId) }
    }

    @Test
    fun `deleted file removes the room and disconnects players`() = runTest {
        wire(backgroundScope)
        val roomId = "doomed-room"
        lobby.createRoom(roomId, "Doomed")
        mockConnection(roomId)

        assertTrue(File(tempDir, "$roomId.json").delete())

        sync.start()
        runCurrent()

        assertFalse(lobby.roomExists(roomId), "A deleted file must remove the room.")
        verify { connectionManager.getConnections(roomId) }
    }
}
