package com.aaronchancey.poker

import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.plugins.configureRouting
import com.aaronchancey.poker.plugins.configureSerialization
import com.aaronchancey.poker.plugins.configureWebSockets
import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.room.RoomFileSync
import com.aaronchancey.poker.room.RoomFileWatcher
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.testing.testApplication
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin

class ApplicationTest {

    /**
     * Confirms that the `/rooms` endpoint answers with the room list.
     *
     * The test injects a [Lobby] that uses a temporary, empty directory. `routeRooms` calls
     * [Lobby.start], which launches the room monitor, and that monitor auto-creates a room for each
     * variant. To keep the lobby empty, the test gives the lobby and the sync a cancelled scope, so
     * their launched coroutines never run. The endpoint must then return an empty JSON array.
     */
    @Test
    fun testRoomsList() = testApplication {
        val tempDir = withContext(Dispatchers.IO) {
            Files.createTempDirectory("poker-app-test")
        }.toFile()
        val inertScope = CoroutineScope(Dispatchers.IO + Job()).also { it.cancel() }
        val connectionManager = ConnectionManager()
        val persistenceManager = FilePersistenceManager(tempDir)
        val watcher = RoomFileWatcher(persistenceManager, inertScope)
        val lobby = Lobby(
            connectionManager = connectionManager,
            persistenceManager = persistenceManager,
            handHistoryStore = persistenceManager,
            roomFileWatcher = watcher,
            clock = Clock.System,
            scope = inertScope,
        )
        val roomFileSync = RoomFileSync(watcher, lobby, connectionManager, persistenceManager, inertScope)

        application {
            install(Koin) {
                modules(
                    module {
                        single<Clock> { Clock.System }
                        single { connectionManager }
                        single { lobby }
                        single { roomFileSync }
                    },
                )
            }
            configureSerialization()
            configureWebSockets()
            configureRouting()
        }

        val response = client.get("/rooms")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("[]", response.bodyAsText())

        tempDir.deleteRecursively()
    }
}
