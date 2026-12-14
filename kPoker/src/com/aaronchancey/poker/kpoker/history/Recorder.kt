package com.aaronchancey.poker.kpoker.history

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.events.GameEvent
import com.aaronchancey.poker.kpoker.game.GamePhase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.scan

/**
 * Builds [HandHistory] records from the [GameEvent] stream that [com.aaronchancey.poker.kpoker.game.PokerGame] emits.
 *
 * The recorder has two entry points:
 * - [recordHand] turns a complete list of events for one hand into a single [HandHistory].
 * - [handHistories] adapts a continuous [Flow] of events into a [Flow] of finished hands.
 */
object Recorder {
    /** The phases that mark a street boundary in a recorded hand. */
    private val STREET_PHASES = setOf(
        GamePhase.PRE_FLOP,
        GamePhase.FLOP,
        GamePhase.TURN,
        GamePhase.RIVER,
        GamePhase.SHOWDOWN,
    )

    /**
     * Builds one [HandHistory] from the events of a single hand.
     *
     * The function reads these events:
     * - `HandStarted` supplies the hand number, the dealer seat, and the start time. This event is necessary.
     * - `PhaseChanged` events for `PRE_FLOP`, `FLOP`, `TURN`, `RIVER`, and `SHOWDOWN` set the street boundaries.
     *   Each street collects the `ActionTaken` and `CommunityCardsDealt` events that follow it, until the next street.
     * - `BlindPosted` events become the `forcedBets`.
     * - `HoleCardsDealt` events record each player's cards. A player appears in `shownCards` only if the player also
     *   did an `Action.Show`.
     * - `HandComplete` events supply the winners.
     *
     * @param events The events of one hand, in the order that they occurred.
     * @return The assembled [HandHistory].
     * @throws IllegalStateException If the list has no `HandStarted` event.
     */
    fun recordHand(events: List<GameEvent>): HandHistory {
        (val handNumber, val dealerSeat, val timestamp) = events.filterIsInstance<GameEvent.HandStarted>().firstOrNull()
            ?: error("The events contain no HandStarted event.")

        val boundaries = events.indices
            .filter { events[it] is GameEvent.PhaseChanged }
            .map { it to (events[it] as GameEvent.PhaseChanged).phase }
            .filter { [_, phase] -> phase in STREET_PHASES }

        val streetEvents = boundaries.mapIndexed { i, [start, phase] ->
            val end = boundaries.getOrNull(i + 1)?.first ?: events.size
            val streetSlice = events.subList(start, end)
            StreetRecord(
                phase = phase,
                communityCards = streetSlice.filterIsInstance<GameEvent.CommunityCardsDealt>().firstOrNull()?.cards ?: emptyList(),
                actions = streetSlice.filterIsInstance<GameEvent.ActionTaken>().map { it.action },
            )
        }

        val dealt = events.filterIsInstance<GameEvent.HoleCardsDealt>()
            .associate { (val playerId, val cards) -> playerId to cards }

        val shownCards = events
            .filterIsInstance<GameEvent.ActionTaken>()
            .map { it.action }
            .filterIsInstance<Action.Show>()
            .mapNotNull { show -> dealt[show.playerId]?.let { show.playerId to it} }
            .toMap()

        val winners = events
            .filterIsInstance<GameEvent.HandComplete>()
            .flatMap { it.winners }

        val forcedBets = events
            .filterIsInstance<GameEvent.BlindPosted>()
            .map { Action.PostBlind(playerId = it.playerId, amount = it.amount, blindType = it.blindType) }

        return HandHistory(
            handNumber = handNumber,
            dealerSeat = dealerSeat,
            playedAt = timestamp,
            forcedBets = forcedBets,
            streets = streetEvents,
            shownCards = shownCards,
            winners = winners,
        )
    }

    /**
     * Converts a continuous [Flow] of [GameEvent] into a [Flow] that emits one [HandHistory] for each finished hand.
     *
     * The operator keeps a [RecorderState] that buffers the events of the current hand. A `HandStarted` event begins a
     * new buffer. A `HandComplete` event builds the [HandHistory] with [recordHand] and emits it. Events that arrive
     * before the first `HandStarted` produce no output.
     *
     * @return A [Flow] of finished hands, in completion order.
     */
    fun Flow<GameEvent>.handHistories(): Flow<HandHistory> = scan(RecorderState()) { state, event -> state.accept(event) }
        .mapNotNull { it.completed }

    private fun RecorderState.accept(event: GameEvent) = when {
        event is GameEvent.HandStarted -> RecorderState(buffer = listOf(event))
        buffer.isEmpty() -> copy(completed = null)
        event is GameEvent.HandComplete -> RecorderState(completed = recordHand(buffer + event))
        else -> copy(buffer = buffer + event)
    }
}

/**
 * The running state that [Recorder.handHistories] folds over the event stream.
 *
 * @property buffer The events of the hand in progress. The buffer is empty before the first `HandStarted`.
 * @property completed The hand that the most recent event finished, or `null` if the most recent event finished no hand.
 */
data class RecorderState(
    val buffer: List<GameEvent> = emptyList(),
    val completed: HandHistory? = null,
)
