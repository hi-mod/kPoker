package com.aaronchancey.poker

import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.room.RoomManager
import com.aaronchancey.poker.routes.ConnectionManagerKey
import com.aaronchancey.poker.routes.RoomManagerKey
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationTest {

    /**
     * Confirms that the `/rooms` endpoint answers with the room list.
     *
     * The test injects a [RoomManager] that uses a temporary, empty directory
     * and does not call [RoomManager.start], so the room monitor does not run
     * and no rooms exist. The endpoint must then return an empty JSON array.
     */
    @Test
    fun testRoomsList() = testApplication {
        val tempDir = Files.createTempDirectory("poker-app-test").toFile()
        val connectionManager = ConnectionManager()
        val roomManager = RoomManager(connectionManager, FilePersistenceManager(tempDir))

        application {
            attributes.put(ConnectionManagerKey, connectionManager)
            attributes.put(RoomManagerKey, roomManager)
            module()
        }

        val response = client.get("/rooms")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("[]", response.bodyAsText())

        tempDir.deleteRecursively()
    }
}
