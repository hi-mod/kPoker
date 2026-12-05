package com.aaronchancey.poker.routes

import com.aaronchancey.poker.room.Lobby
import com.aaronchancey.poker.ws.ConnectionManager
import io.ktor.util.AttributeKey

val LobbyKey = AttributeKey<Lobby>("RoomManager")
val ConnectionManagerKey = AttributeKey<ConnectionManager>("ConnectionManager")
