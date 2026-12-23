package com.aaronchancey.poker.presentation.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds the back stack of the app.
 *
 * The last route is on top. The lobby is always in the stack.
 */
class Navigator {
    /** Open routes, from the bottom to the top. */
    val backStack: StateFlow<List<NavRoute>>
        field = MutableStateFlow<List<NavRoute>>(listOf(NavRoute.Lobby))

    /**
     * Opens [room] on top of the stack.
     *
     * If a room with the same ID is open, this function moves that room to the top.
     */
    fun open(room: NavRoute.Room) = backStack.update { stack ->
        stack.raise(stack.findRoom(room.roomId) ?: room)
    }

    /** Moves [route] to the top. If [route] is not open, the stack does not change. */
    fun focus(route: NavRoute) = backStack.update { stack ->
        if (route in stack) stack.raise(route) else stack
    }

    /** Closes the room with [roomId]. */
    fun close(roomId: String) = backStack.update { stack ->
        stack.filterNot { it is NavRoute.Room && it.roomId == roomId }
    }
}

private fun List<NavRoute>.raise(route: NavRoute) = buildList {
    addAll(this@raise)
    remove(route)
    add(route)
}

private fun List<NavRoute>.findRoom(roomId: String) = filterIsInstance<NavRoute.Room>().find { it.roomId == roomId }
