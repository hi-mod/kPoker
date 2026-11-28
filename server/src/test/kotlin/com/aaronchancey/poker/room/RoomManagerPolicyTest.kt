package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.ws.ConnectionManager
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Guards that [RoomManager.createRoom] enforces [RoomPolicy].
 *
 * The policy map is tested on its own in RoomPolicyTest. These tests prove the
 * chokepoint consults it, so a disallowed pair cannot build a room from any
 * caller. A disallowed pair must throw before the room reaches the map or disk.
 */
class RoomManagerPolicyTest {

    private lateinit var tempDir: File
    private lateinit var persistenceManager: FilePersistenceManager
    private lateinit var connectionManager: ConnectionManager
    private lateinit var roomManager: RoomManager

    @Before
    fun setup() {
        tempDir = Files.createTempDirectory("poker-policy-test").toFile()
        persistenceManager = FilePersistenceManager(tempDir)
        connectionManager = mockk(relaxed = true)
        roomManager = RoomManager(connectionManager, persistenceManager)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `createRoom rejects no-limit omaha`() {
        assertFailsWith<IllegalArgumentException> {
            roomManager.createRoom(
                roomId = "nlo",
                roomName = "No-Limit Omaha",
                variant = GameVariant.OMAHA,
                limitType = LimitType.NO_LIMIT,
            )
        }
    }

    @Test
    fun `createRoom rejects no-limit omaha hi-lo`() {
        assertFailsWith<IllegalArgumentException> {
            roomManager.createRoom(
                roomId = "nlo-hilo",
                roomName = "No-Limit Omaha Hi-Lo",
                variant = GameVariant.OMAHA_HI_LO,
                limitType = LimitType.NO_LIMIT,
            )
        }
    }

    @Test
    fun `createRoom does not persist a rejected room`() {
        runCatching {
            roomManager.createRoom(
                roomId = "nlo",
                roomName = "No-Limit Omaha",
                variant = GameVariant.OMAHA,
                limitType = LimitType.NO_LIMIT,
            )
        }

        assertEquals(null, roomManager.getRoom("nlo"), "A rejected pair must not register a room.")
    }

    @Test
    fun `createRoom allows pot-limit omaha`() {
        val room = roomManager.createRoom(
            roomId = "plo",
            roomName = "Pot-Limit Omaha",
            variant = GameVariant.OMAHA,
            limitType = LimitType.POT_LIMIT,
        )

        assertEquals("plo", room.config.roomId)
    }

    @Test
    fun `createRoom allows no-limit holdem`() {
        val room = roomManager.createRoom(
            roomId = "nlh",
            roomName = "No-Limit Hold'em",
            variant = GameVariant.TEXAS_HOLDEM,
            limitType = LimitType.NO_LIMIT,
        )

        assertEquals("nlh", room.config.roomId)
    }
}
