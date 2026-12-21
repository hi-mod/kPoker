package com.aaronchancey.poker.routes

import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.shared.message.ClientMessage
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.server.application.log
import io.ktor.server.routing.Route
import io.ktor.server.routing.application
import io.ktor.server.websocket.receiveDeserialized
import io.ktor.server.websocket.sendSerialized
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.ensureActive
import org.koin.ktor.ext.inject

fun Route.routeGameSocket() {
    val lobby by inject<Lobby>()
    val connectionManager by inject<ConnectionManager>()
    val clock by inject<Clock>()

    webSocket("/ws/room/{roomId}") {
        val roomId = call.parameters["roomId"]
            ?: return@webSocket close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Missing roomId"))

        val room = lobby.getRoom(roomId)
        if (room == null) {
            application.log.warn("[GameSocket] Room not found: roomId=$roomId")
            return@webSocket close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Room not found"))
        }

        // Reuse existing playerId if provided, otherwise generate new
        val requestedPlayerId = call.parameters["playerId"]
        val isReturningPlayer = !requestedPlayerId.isNullOrBlank()
        val playerId = if (isReturningPlayer) requestedPlayerId else Uuid.random().toString()

        application.log.info("[GameSocket] Connection opened: roomId=$roomId, requestedPlayerId=$requestedPlayerId, assignedPlayerId=$playerId, isReturningPlayer=$isReturningPlayer")

        // Send welcome message
        application.log.info("[GameSocket] Sending Welcome: playerId=$playerId")
        sendSerialized<ServerMessage>(ServerMessage.Welcome(playerId))

        // One instance for this connection. Built before the loop.
        val socketSession = GameSocketSession(
            playerId = playerId,
            room = room,
            roomId = roomId,
            connectionManager = connectionManager,
            session = this,
            clock = clock,
            log = application.log,
        )

        try {
            while (true) {
                val message = receiveDeserialized<ClientMessage>()
                application.log.info("Received message from player $playerId: $message")
                socketSession.handleClientMessage(message)
            }
        } catch (_: ClosedReceiveChannelException) {
            application.log.info("[GameSocket] Client disconnected (channel closed): playerId=$playerId, roomId=$roomId")
        } catch (e: Exception) {
            if (e is CancellationException) {
                ensureActive()
            }
            application.log.error("[GameSocket] Error: playerId=$playerId, roomId=$roomId, error=${e.message}")
            sendSerialized<ServerMessage>(ServerMessage.Error("INTERNAL_ERROR", e.message ?: "Unknown error"))
        } finally {
            // Cleanup on disconnect
            application.log.info("[GameSocket] Cleaning up: playerId=$playerId, roomId=$roomId, wasJoined=${socketSession.isJoined}")
            if (socketSession.isJoined) {
                connectionManager.removeConnection(roomId, playerId)
                connectionManager.broadcast(roomId, ServerMessage.PlayerDisconnected(playerId))
                application.log.info("[GameSocket] Player disconnected broadcast sent: playerId=$playerId")

                // NOTE: We do NOT stand the player up here anymore.
                // This allows them to reconnect and resume their seat.
                // The room logic should eventually time out inactive players (future improvement).
            }
        }
    }
}
