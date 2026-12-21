package com.aaronchancey.poker.routes

import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.room.GameSession
import com.aaronchancey.poker.shared.message.ClientMessage
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import com.aaronchancey.poker.ws.PlayerConnection
import io.ktor.server.websocket.WebSocketServerSession
import io.ktor.server.websocket.sendSerialized
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlin.time.Clock
import org.slf4j.Logger

/**
 * Handles every message from one WebSocket client for the life of the connection.
 *
 * Create one instance per connection, before the receive loop. The instance holds the mutable
 * session state ([isJoined] and [playerName]) that must persist between messages. Ktor runs one
 * coroutine per connection, so these fields need no synchronization.
 *
 * @property playerId the stable identifier for this client. A reconnecting client reuses it.
 * @property room the server-side game room for this connection.
 * @property roomId the identifier of [room].
 * @property connectionManager the registry of live connections. Broadcasts go through it.
 * @property session the raw WebSocket session for point-to-point replies to this client.
 * @property clock the time source for timestamped events.
 * @property log the application logger.
 */
internal class GameSocketSession(
    val playerId: String,
    val room: GameSession,
    val roomId: String,
    val connectionManager: ConnectionManager,
    val session: WebSocketServerSession,
    val clock: Clock,
    val log: Logger,
) {
    /**
     * True if the client must join the room before the server accepts this message.
     *
     * This is a server authorization rule, so it lives here and not on the shared [ClientMessage]
     * type. Every message except [ClientMessage.JoinRoom] needs a prior join.
     */
    private val ClientMessage.requiresJoin: Boolean
        get() = this !is ClientMessage.JoinRoom

    /** The display name the client chose at join time. It defaults to a short name from [playerId]. */
    var playerName: String = "Player-${playerId.take(4)}"
        private set

    /** True after a successful [ClientMessage.JoinRoom]. The receive loop reads it during cleanup. */
    var isJoined: Boolean = false
        private set

    /**
     * Checks the join requirement, then dispatches [message] to its handler.
     *
     * If [message] needs a joined player and the client did not join, this sends a NOT_JOINED error
     * and returns.
     *
     * @param message the decoded message from the client.
     */
    suspend fun handleClientMessage(message: ClientMessage) {
        if (message.requiresJoin && !isJoined) {
            sendError("NOT_JOINED", "Must join room first")
            return
        }

        when (message) {
            is ClientMessage.JoinRoom -> joinRoom(message)
            is ClientMessage.LeaveRoom -> session.close(CloseReason(CloseReason.Codes.NORMAL, "Player left"))
            is ClientMessage.TakeSeat -> takeSeat(message)
            is ClientMessage.LeaveSeat -> leaveSeat()
            is ClientMessage.PerformAction -> performAction(message)
            is ClientMessage.ToggleSitOut -> toggleSitOut()
            is ClientMessage.SendChat -> sendChat(message)
            is ClientMessage.RequestHandHistory -> requestHandHistory(message)
        }
    }

    /**
     * Handles a request for hand history.
     *
     * This handler is not implemented. It accepts the message and does nothing.
     *
     * @param message the request, with an optional history index.
     */
    private fun requestHandHistory(message: ClientMessage.RequestHandHistory) {
    }

    /**
     * Broadcasts a chat message to every client in the room.
     *
     * @param message the chat text from this client.
     */
    private suspend fun sendChat(message: ClientMessage.SendChat) {
        connectionManager.broadcast(
            roomId,
            ServerMessage.GameEventOccurred(GameEvent.ChatMessage(playerId, message.message, clock.now().toEpochMilliseconds())),
        )
    }

    /**
     * Toggles the sit-out state of this player.
     *
     * On success, the room broadcasts the new state through game events. On failure, this sends a
     * SIT_OUT_ERROR to this client.
     */
    private suspend fun toggleSitOut() {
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

    /**
     * Applies a betting action for this player.
     *
     * On success, the room broadcasts the new state through game events. On failure, this sends an
     * ACTION_ERROR to this client.
     *
     * @param message the action to apply.
     */
    private suspend fun performAction(message: ClientMessage.PerformAction) {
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

    /**
     * Stands this player up from the seat. The player stays in the room as a spectator.
     *
     * On success, this sends the updated game state to this client. On failure, this sends a
     * STAND_ERROR.
     */
    private suspend fun leaveSeat() {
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

    /**
     * Seats this player at the requested seat, then tries to start a hand.
     *
     * On success, this sends the updated game state and calls [GameSession.startHandIfReady]. On
     * failure, this sends a SEAT_ERROR.
     *
     * @param message the seat number and buy-in amount.
     */
    private suspend fun takeSeat(message: ClientMessage.TakeSeat) {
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

    /**
     * Joins this client to the room and sends the current room state.
     *
     * If the client already joined, this sends an ALREADY_JOINED error and returns. After it
     * registers the connection, this marks the client joined, sends [ServerMessage.RoomJoined] and
     * the visible game state, and tells the other clients that this player connected. For a
     * reconnecting player, this also replays any pending action or showdown request.
     *
     * @param message the join request, with the chosen display name.
     */
    private suspend fun joinRoom(message: ClientMessage.JoinRoom) {
        if (isJoined) {
            log.warn("[GameSocket] JoinRoom rejected - already joined: playerId=$playerId")
            session.sendSerialized<ServerMessage>(ServerMessage.Error("ALREADY_JOINED", "Already joined room"))
            return
        }
        playerName = message.playerName
        log.info("[GameSocket] JoinRoom: playerId=$playerId, requestedName=${message.playerName}, roomId=$roomId")

        val connection = PlayerConnection(playerId, message.playerName, session)
        connectionManager.addConnection(roomId, connection)
        isJoined = true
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

    /**
     * Sends an error message to this client.
     *
     * @param code the short error code, for example NOT_JOINED.
     * @param detail the human-readable error text.
     */
    private suspend fun sendError(code: String, detail: String) = session.sendSerialized<ServerMessage>(ServerMessage.Error(code, detail))
}
