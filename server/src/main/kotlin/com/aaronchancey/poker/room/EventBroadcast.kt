package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GameState

data class EventBroadcast(
    val event: GameEvent,
    val state: GameState,
    val actionRequest: ActionRequest? = null,
    val showdownRequest: ShowdownRequest? = null,
)
