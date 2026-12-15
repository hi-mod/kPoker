package com.aaronchancey.poker.routes

import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.room.GameSession
import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.shared.message.ClientMessage
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import com.aaronchancey.poker.ws.PlayerConnection
import io.ktor.server.application.log
import io.ktor.server.routing.Route
import io.ktor.server.routing.application
import io.ktor.server.websocket.WebSocketServerSession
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
import org.slf4j.Logger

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

        var playerName = "Player-${playerId.take(4)}"
        var isJoined = false

        // Send welcome message
        application.log.info("[GameSocket] Sending Welcome: playerId=$playerId")
        sendSerialized<ServerMessage>(ServerMessage.Welcome(playerId))

        try {
            while (true) {
                val message = receiveDeserialized<ClientMessage>()
                application.log.info("Received message from player $playerId: $message")
                handleClientMessage(
                    message = message,
                    playerId = playerId,
                    playerName = playerName,
                    room = room,
                    roomId = roomId,
                    connectionManager = connectionManager,
                    session = this,
                    isJoined = isJoined,
                    onJoined = { name ->
                        playerName = name
                        isJoined = true
                    },
                    clock = clock,
                    log = application.log,
                )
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
            application.log.info("[GameSocket] Cleaning up: playerId=$playerId, roomId=$roomId, wasJoined=$isJoined")
            if (isJoined) {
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

private suspend fun handleClientMessage(
    message: ClientMessage,
    playerId: String,
    playerName: String,
    room: GameSession,
    roomId: String,
    connectionManager: ConnectionManager,
    session: WebSocketServerSession,
    isJoined: Boolean,
    onJoined: (String) -> Unit,
    clock: Clock,
    log: Logger,
) {
    when (message) {
        is ClientMessage.JoinRoom -> joinRoom(log, playerId, message, isJoined, roomId, session, connectionManager, onJoined, room)
        is ClientMessage.LeaveRoom -> session.close(CloseReason(CloseReason.Codes.NORMAL, "Player left"))
        is ClientMessage.TakeSeat -> takeSeat(isJoined, session, room, playerId, playerName, message)
        is ClientMessage.LeaveSeat -> leaveSeat(isJoined, session, room, playerId)
        is ClientMessage.PerformAction -> performAction(isJoined, session, room, playerId, message)
        is ClientMessage.ToggleSitOut -> toggleSitOut(isJoined, session, room, playerId)
        is ClientMessage.SendChat -> sendChat(isJoined, session, connectionManager, roomId, playerId, message, clock)
        is ClientMessage.RequestHandHistory -> requestHandHistory(message)
    }
}

private fun requestHandHistory(message: ClientMessage.RequestHandHistory) {
    TODO("Not yet implemented")
}

private suspend fun sendChat(
    isJoined: Boolean,
    session: WebSocketServerSession,
    connectionManager: ConnectionManager,
    roomId: String,
    playerId: String,
    message: ClientMessage.SendChat,
    clock: Clock,
) {
    if (!isJoined) {
        session.sendSerialized<ServerMessage>(ServerMessage.Error("NOT_JOINED", "Must join room first"))
        return
    }

    connectionManager.broadcast(
        roomId,
        ServerMessage.GameEventOccurred(GameEvent.ChatMessage(playerId, message.message, clock.now().toEpochMilliseconds())),
    )
}

private suspend fun toggleSitOut(
    isJoined: Boolean,
    session: WebSocketServerSession,
    room: GameSession,
    playerId: String,
) {
    if (!isJoined) {
        session.sendSerialized<ServerMessage>(ServerMessage.Error("NOT_JOINED", "Must join room first"))
        return
    }

    val result = room.toggleSitOut(playerId)
    result.fold(
        onSuccess = {
            // State updates are broadcast via game events
        },
        onFailure = { e ->
            session.sendSerialized<ServerMessage>(
                ServerMessage.Error("SIT_OUT_ERROR", e.message ?: "Cannot toggle sit-out"),
            )
        },
    )
}

private suspend fun performAction(
    isJoined: Boolean,
    session: WebSocketServerSession,
    room: GameSession,
    playerId: String,
    message: ClientMessage.PerformAction,
) {
    if (!isJoined) {
        session.sendSerialized<ServerMessage>(ServerMessage.Error("NOT_JOINED", "Must join room first"))
        return
    }

    val result = room.performAction(playerId, message.action)
    result.fold(
        onSuccess = {
            // State updates are broadcast via game events
        },
        onFailure = { e ->
            session.sendSerialized<ServerMessage>(ServerMessage.Error("ACTION_ERROR", e.message ?: "Invalid action"))
        },
    )
}

private suspend fun leaveSeat(
    isJoined: Boolean,
    session: WebSocketServerSession,
    room: GameSession,
    playerId: String,
) {
    if (!isJoined) {
        session.sendSerialized<ServerMessage>(ServerMessage.Error("NOT_JOINED", "Must join room first"))
        return
    }

    val result = room.standPlayer(playerId)
    result.fold(
        onSuccess = { _ ->
            session.sendSerialized<ServerMessage>(ServerMessage.GameStateUpdate(room.getGameState()))
        },
        onFailure = { e ->
            session.sendSerialized<ServerMessage>(ServerMessage.Error("STAND_ERROR", e.message ?: "Cannot leave seat"))
        },
    )
}

private suspend fun takeSeat(
    isJoined: Boolean,
    session: WebSocketServerSession,
    room: GameSession,
    playerId: String,
    playerName: String,
    message: ClientMessage.TakeSeat,
) {
    if (!isJoined) {
        session.sendSerialized<ServerMessage>(ServerMessage.Error("NOT_JOINED", "Must join room first"))
        return
    }

    val _ = room.seatPlayer(playerId, playerName, message.seatNumber, message.buyIn)
        .fold(
            onSuccess = {
                session.sendSerialized<ServerMessage>(ServerMessage.GameStateUpdate(room.getGameState()))
                // Try to start hand if enough players
                room.startHandIfReady()
            },
            onFailure = { e ->
                session.sendSerialized<ServerMessage>(ServerMessage.Error("SEAT_ERROR", e.message ?: "Cannot take seat"))
            },
        )
}

private suspend fun joinRoom(
    log: Logger,
    playerId: String,
    message: ClientMessage.JoinRoom,
    isJoined: Boolean,
    roomId: String,
    session: WebSocketServerSession,
    connectionManager: ConnectionManager,
    onJoined: (String) -> Unit,
    room: GameSession,
) {
    log.info("[GameSocket] JoinRoom: playerId=$playerId, requestedName=${message.playerName}, alreadyJoined=$isJoined, roomId=$roomId")
    if (isJoined) {
        log.warn("[GameSocket] JoinRoom rejected - already joined: playerId=$playerId")
        session.sendSerialized<ServerMessage>(ServerMessage.Error("ALREADY_JOINED", "Already joined room"))
        return
    }

    val connection = PlayerConnection(playerId, message.playerName, session)
    connectionManager.addConnection(roomId, connection)
    onJoined(message.playerName)
    log.info("[GameSocket] JoinRoom success: playerId=$playerId, playerName=${message.playerName}")

    // Send room info and current state
    session.sendSerialized<ServerMessage>(ServerMessage.RoomJoined(room.getRoomInfo()))
    room.broadcastVisibleGameState()
    // session.sendSerialized<ServerMessage>(ServerMessage.GameStateUpdate(room.getGameState()))

    // If it's this player's turn, send the action request
    room.getActionRequest()?.let { actionRequest ->
        if (actionRequest.playerId == playerId) {
            log.info("[GameSocket] Sending pending action request to rejoined player: playerId=$playerId")
            session.sendSerialized<ServerMessage>(ServerMessage.ActionRequired(actionRequest))
        }
    }

    room.getShowdownRequest()?.let { showdownRequest ->
        if (showdownRequest.playerId == playerId) {
            log.info("[GameSocket] Sending pending showdown request to rejoined player: playerId=$playerId")
            session.sendSerialized<ServerMessage>(ServerMessage.ShowdownRequired(showdownRequest))
        }
    }

    // Notify others
    connectionManager.broadcastExcept(
        roomId,
        playerId,
        ServerMessage.PlayerConnected(playerId, message.playerName),
    )
}
