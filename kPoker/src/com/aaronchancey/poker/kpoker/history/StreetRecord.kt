package com.aaronchancey.poker.kpoker.history

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.game.GamePhase
import kotlinx.serialization.Serializable

/**
 * The record of one street within a hand.
 *
 * @property phase The street that this record covers: `PRE_FLOP`, `FLOP`, `TURN`, `RIVER`, or `SHOWDOWN`.
 * @property communityCards The community cards that the dealer dealt on this street. The list is empty if the dealer
 *   dealt no community cards on this street.
 * @property actions The player actions on this street, in order. Each [Action] holds its own `playerId`.
 */
@Serializable
data class StreetRecord(
    val phase: GamePhase,
    val communityCards: List<Card>,
    val actions: List<Action>,
)
