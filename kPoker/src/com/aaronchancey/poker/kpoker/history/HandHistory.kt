package com.aaronchancey.poker.kpoker.history

import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.core.Card
import com.aaronchancey.poker.kpoker.game.Winner
import com.aaronchancey.poker.kpoker.player.PlayerId
import kotlinx.serialization.Serializable

/**
 * The complete record of one played hand.
 *
 * @property handNumber The hand number from the `HandStarted` event.
 * @property playedAt The start time of the hand, in epoch milliseconds, from the `HandStarted` event.
 * @property dealerSeat The dealer seat from the `HandStarted` event.
 * @property forcedBets The blinds and antes that players posted.
 * @property streets The record of each street, in order.
 * @property shownCards The hole cards of each player who did an `Action.Show`. Mucked hands do not appear here.
 * @property winners The winners of the hand, from the `HandComplete` event.
 */
@Serializable
data class HandHistory(
    val handNumber: Long,
    val playedAt: Long,
    val dealerSeat: Int,
    val forcedBets: List<Action.PostBlind>,
    val streets: List<StreetRecord>,
    val shownCards: Map<PlayerId, List<Card>>,
    val winners: List<Winner>,
)
