package com.aaronchancey.poker.routes

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.persistence.FilePersistenceManager
import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.room.RoomFileSync
import com.aaronchancey.poker.room.RoomFileWatcher
import com.aaronchancey.poker.room.RoomPolicy
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.application
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable
data class CreateRoomRequest(
    val roomName: String,
    val maxPlayers: Int = 9,
    val smallBlind: ChipAmount = 1.0,
    val bigBlind: ChipAmount = 2.0,
    val minBuyIn: ChipAmount = 40.0,
    val maxBuyIn: ChipAmount = 200.0,
    val variant: GameVariant = GameVariant.TEXAS_HOLDEM,
    val limitType: LimitType = LimitType.FIXED_LIMIT,
)

fun Route.routeRooms() {
    val roomManager = application.attributes.getOrNull(LobbyKey) ?: run {
        val persistenceManager = FilePersistenceManager()
        val roomFileWatcher = RoomFileWatcher(persistenceManager)
        val connectionManager = application.attributes.getOrNull(ConnectionManagerKey) ?: ConnectionManager()
        val lobby = Lobby(connectionManager, persistenceManager, roomFileWatcher)
        val roomFileSync = RoomFileSync(roomFileWatcher, lobby, connectionManager, persistenceManager)
        lobby.start()
        roomFileSync.start()

        // Hook into shutdown to save rooms
        application.monitor.subscribe(ApplicationStopping) {
            lobby.saveAllRooms()
            lobby.stop()
            roomFileSync.stop()
        }

        application.attributes.put(LobbyKey, lobby)
        application.attributes.put(ConnectionManagerKey, connectionManager)
        lobby
    }

    // Hook into shutdown to save rooms
    application.monitor.subscribe(ApplicationStopping) { roomManager.saveAllRooms() }

    route("/rooms") {
        get {
            val rooms = roomManager.listRooms().sortedBy { it.roomName }
            call.respond(rooms)
        }

        post {
            val request = call.receive<CreateRoomRequest>()

            if (RoomPolicy.isAllowed(request.variant, request.limitType).not()) {
                call.respond(HttpStatusCode.BadRequest)
                return@post
            }

            val roomId = Uuid.random().toString().take(8)

            val room = roomManager.createRoom(
                roomId = roomId,
                roomName = request.roomName,
                maxPlayers = request.maxPlayers,
                smallBlind = request.smallBlind,
                bigBlind = request.bigBlind,
                minBuyIn = request.minBuyIn,
                maxBuyIn = request.maxBuyIn,
                variant = request.variant,
                limitType = request.limitType,
            )

            call.respond(HttpStatusCode.Created, room.getRoomInfo())
        }

        get("/{roomId}") {
            val roomId = call.parameters["roomId"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing roomId")

            val room = roomManager.getRoom(roomId)
                ?: return@get call.respond(HttpStatusCode.NotFound, "Room not found")

            call.respond(room.getRoomInfo())
        }
    }
}
