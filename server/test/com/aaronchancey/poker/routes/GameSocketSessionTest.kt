package com.aaronchancey.poker.routes

import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.plugins.configureRouting
import com.aaronchancey.poker.plugins.configureSerialization
import com.aaronchancey.poker.plugins.configureWebSockets
import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.room.RoomFileSync
import com.aaronchancey.poker.room.RoomFileWatcher
import com.aaronchancey.poker.shared.message.ClientMessage
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.receiveDeserialized
import io.ktor.client.plugins.websocket.sendSerialized
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.server.application.install
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import org.koin.dsl.module
import org.koin.ktor.plugin.Koin

/**
 * Integration tests for the join guard in [GameSocketSession].
 *
 * Each test starts a real Ktor test server with a real WebSocket, because the handler sends every
 * reply through Ktor's reified inline `sendSerialized`, which a unit-level mock cannot intercept.
 * The tests assert on the messages a real client receives.
 *
 * The tests exercise the state machine that had the join bugs:
 * - A message that needs a prior join is rejected before the join.
 * - [ClientMessage.JoinRoom] itself is not gated by the guard.
 * - A second join is rejected.
 */
class GameSocketSessionTest {

    private val roomId = "testRoom"

    @Test
    fun guardRejectsMessageBeforeJoin() = runSocketTest { client ->
        client.webSocket("/ws/room/$roomId") {
            assertIs<ServerMessage.Welcome>(receiveDeserialized<ServerMessage>())

            // A guarded message before any join must be refused.
            sendSerialized(ClientMessage.ToggleSitOut as ClientMessage)

            val reply = receiveDeserialized<ServerMessage>()
            assertIs<ServerMessage.Error>(reply)
            assertEquals("NOT_JOINED", reply.code)
        }
    }

    @Test
    fun joinRoomIsNotGatedAndSucceeds() = runSocketTest { client ->
        client.webSocket("/ws/room/$roomId?playerId=p1") {
            assertIs<ServerMessage.Welcome>(receiveDeserialized<ServerMessage>())

            // JoinRoom is the one message the guard must let through for an un-joined client.
            sendSerialized(ClientMessage.JoinRoom("Alice") as ClientMessage)

            assertIs<ServerMessage.RoomJoined>(receiveDeserialized<ServerMessage>())
            assertIs<ServerMessage.GameStateUpdate>(receiveDeserialized<ServerMessage>())
        }
    }

    @Test
    fun secondJoinIsRejected() = runSocketTest { client ->
        client.webSocket("/ws/room/$roomId?playerId=p2") {
            assertIs<ServerMessage.Welcome>(receiveDeserialized<ServerMessage>())

            sendSerialized(ClientMessage.JoinRoom("Bob") as ClientMessage)
            assertIs<ServerMessage.RoomJoined>(receiveDeserialized<ServerMessage>())
            assertIs<ServerMessage.GameStateUpdate>(receiveDeserialized<ServerMessage>())

            // A second join on the same connection must be refused.
            sendSerialized(ClientMessage.JoinRoom("Bob") as ClientMessage)

            val reply = receiveDeserialized<ServerMessage>()
            assertIs<ServerMessage.Error>(reply)
            assertEquals("ALREADY_JOINED", reply.code)
        }
    }

    /**
     * Starts a test server with one empty room, then runs [block] with a WebSocket client.
     *
     * The server gets its own application-scoped Koin graph, so parallel tests do not share state.
     * Persistence writes to a temporary directory that the test removes at the end.
     *
     * @param block the test body. It receives a WebSocket-capable [HttpClient].
     */
    private fun runSocketTest(block: suspend ApplicationTestBuilder.(client: HttpClient) -> Unit) {
        val tempDir = File("build/tmp/gss_${System.nanoTime()}").apply { mkdirs() }
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            testApplication {
                val connectionManager = ConnectionManager()
                val persistence = FilePersistenceManager(tempDir)
                val watcher = RoomFileWatcher(persistence, scope)
                val lobby = Lobby(
                    connectionManager = connectionManager,
                    persistenceManager = persistence,
                    handHistoryStore = persistence,
                    roomFileWatcher = watcher,
                    clock = Clock.System,
                    scope = scope,
                )
                val roomFileSync = RoomFileSync(watcher, lobby, connectionManager, persistence, scope)
                lobby.createRoom(roomId, "Test Room")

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

                val client = createClient {
                    install(WebSockets) {
                        contentConverter = KotlinxWebsocketSerializationConverter(Json { ignoreUnknownKeys = true })
                    }
                }

                block(client)
            }
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }
}
