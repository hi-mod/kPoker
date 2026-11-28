package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.evaluation.LoHandEvaluator
import com.aaronchancey.poker.kpoker.evaluation.bestHands
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.game.ShowdownOps
import com.aaronchancey.poker.kpoker.game.VariantStrategy
import com.aaronchancey.poker.kpoker.game.Winner
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.ShowdownStatus

/**
 * The shared showdown steps. Each [VariantStrategy] delegates to one instance.
 * The class holds no state of its own.
 */
class ShowdownOpsImpl : ShowdownOps {
    override fun checkCommonWinners(state: GameState): List<Winner>? {
        val playersInHand = state.table.getPlayersInHand()

        if (playersInHand.size == 1) {
            val winner = playersInHand.first()
            return listOf(
                Winner(
                    playerId = winner.player.id,
                    amount = state.totalPot,
                    handDescription = "Last player standing",
                ),
            )
        }

        val showingPlayers = playersInHand.filter { it.showdownStatus == ShowdownStatus.SHOWN }

        if (showingPlayers.isEmpty()) {
            return listOf(
                Winner(
                    playerId = playersInHand.first().player.id,
                    amount = state.totalPot,
                    handDescription = "No shown hands",
                ),
            )
        }
        return null
    }

    override fun awardPot(
        state: GameState,
        winners: List<Pair<PlayerState, EvaluatedHand>>,
        potPortion: Double,
        potTypeSuffix: String,
    ): List<Winner> {
        val result = mutableListOf<Winner>()
        for ((amount, eligiblePlayerIds, isMain) in state.potManager.pots) {
            val eligibleWinners = winners.filter { it.first.player.id in eligiblePlayerIds }
            if (eligibleWinners.isNotEmpty()) {
                val amountForThisGroup = amount * potPortion
                val share = amountForThisGroup / eligibleWinners.size
                for ((player, hand) in eligibleWinners) {
                    result.add(
                        Winner(
                            playerId = player.player.id,
                            amount = share,
                            handDescription = hand.description(),
                            potType = (if (isMain) "main" else "side") + potTypeSuffix,
                        ),
                    )
                }
            }
        }
        return result
    }
}

/**
 * The Texas Hold'em showdown rules. The best 5-card high hand wins the pot.
 *
 * @param showdownOps The shared showdown steps, held by delegation.
 */
class TexasHoldemStrategy(private val showdownOps: ShowdownOps) :
    VariantStrategy,
    ShowdownOps by showdownOps {

    override val metadata = TexasHoldemMetaData
    override val gameVariant = GameVariant.TEXAS_HOLDEM

    override fun evaluateHands(state: GameState): List<Winner> {
        checkCommonWinners(state)?.let { return it }

        val showingPlayers = state.table.getPlayersInHand().filter { it.showdownStatus == ShowdownStatus.SHOWN }

        val playerHands = showingPlayers.map { player ->
            val bestHand = metadata.handEvaluationRule.highEvaluator.findBestHand(player.holeCards, state.communityCards)
            player to (bestHand ?: error("showing player ${player.player.id}"))
        }

        val sortedHands = playerHands.sortedByDescending { it.second }
        val bestHand = sortedHands.first().second
        val winners = sortedHands.filter { it.second.compareTo(bestHand) == 0 }

        return awardPot(state, winners)
    }
}

/**
 * The Omaha showdown rules, for both the high-only and the Hi-Lo variants.
 *
 * The variant decides whether the pot splits. The strategy reads this from
 * [metadata], so it needs no separate flag. See [HandEvaluationRule.hasLow].
 *
 * @param showdownOps The shared showdown steps, held by delegation.
 * @param gameVariant The Omaha variant, [GameVariant.OMAHA] or
 *   [GameVariant.OMAHA_HI_LO]. It supplies the metadata and the evaluators.
 */
class OmahaStrategy(
    private val showdownOps: ShowdownOps,
    override val gameVariant: GameVariant,
) : VariantStrategy,
    ShowdownOps by showdownOps {

    override val metadata = gameVariant.gameMetaData

    /**
     * Picks the high winners, and the low winners for a Hi-Lo game.
     *
     * The function reads each player's best hands once through
     * [HandEvaluationRule.bestHands]. For a high-only variant it awards the
     * whole pot to the high winners. For a Hi-Lo variant it splits each pot
     * between the high winners and the qualifying low winners.
     */
    override fun evaluateHands(state: GameState): List<Winner> {
        checkCommonWinners(state)?.let { return it }

        val showingPlayers = state.table.getPlayersInHand().filter { it.showdownStatus == ShowdownStatus.SHOWN }

        val playerBestHands = showingPlayers.map { player ->
            player to metadata.handEvaluationRule.bestHands(player.holeCards, state.communityCards)
        }

        val hiWinners = findBestHands(playerBestHands.map { it.first to it.second.hi })

        if (metadata.handEvaluationRule.hasLow.not()) return awardPot(state, hiWinners)

        val loContenders = playerBestHands.mapNotNull { (player, sh) -> sh.lo?.let { player to it } }
        val loWinners = if (loContenders.isEmpty()) emptyList() else findBestLoHands(loContenders)

        return awardPotHiLoManual(state, hiWinners, loWinners)
    }

    /**
     * Splits each pot between the high winners and the low winners.
     *
     * If there are low winners, the high side and the low side each take half
     * of the pot. If there are no low winners, the high side takes the whole
     * pot. If a pot has high winners but no eligible low winners, the high
     * winners also take the low half ("Hi scoops").
     *
     * @param state The game state. The pots come from its pot manager.
     * @param hiWinners The winners of the high hand.
     * @param loWinners The winners of the low hand. Empty if no low qualifies.
     * @return One [Winner] for each eligible winner in each pot.
     */
    private fun awardPotHiLoManual(
        state: GameState,
        hiWinners: List<Pair<PlayerState, EvaluatedHand>>,
        loWinners: List<Pair<PlayerState, EvaluatedHand>>,
    ): List<Winner> {
        val result = mutableListOf<Winner>()
        for ((amount, eligiblePlayerIds, isMain) in state.potManager.pots) {
            val hiShare = if (loWinners.isEmpty()) amount else amount / 2
            val loShare = amount - hiShare

            val eligibleHi = hiWinners.filter { it.first.player.id in eligiblePlayerIds }
            if (eligibleHi.isNotEmpty()) {
                val perPlayer = hiShare / eligibleHi.size
                for ((player, hand) in eligibleHi) {
                    result.add(Winner(player.player.id, perPlayer, hand.description(), if (isMain) "main-hi" else "side-hi"))
                }
            }

            if (loWinners.isNotEmpty()) {
                val eligibleLo = loWinners.filter { it.first.player.id in eligiblePlayerIds }
                if (eligibleLo.isNotEmpty()) {
                    val perPlayer = loShare / eligibleLo.size
                    for ((player, hand) in eligibleLo) {
                        result.add(Winner(player.player.id, perPlayer, "Lo: ${hand.description()}", if (isMain) "main-lo" else "side-lo"))
                    }
                } else if (eligibleHi.isNotEmpty()) {
                    val perPlayer = loShare / eligibleHi.size
                    for ((player, _) in eligibleHi) {
                        result.add(Winner(player.player.id, perPlayer, "Hi scoops", if (isMain) "main" else "side"))
                    }
                }
            }
        }
        return result
    }

    /**
     * Returns the players who tie for the best high hand.
     *
     * @param hands Each player and that player's best high hand.
     * @return The players whose hand equals the best. More than one player ties
     *   for a split.
     */
    private fun findBestHands(hands: List<Pair<PlayerState, EvaluatedHand>>): List<Pair<PlayerState, EvaluatedHand>> {
        val sorted = hands.sortedByDescending { it.second }
        val best = sorted.first().second
        return sorted.filter { it.second.compareTo(best) == 0 }
    }

    /**
     * Returns the players who tie for the best (lowest) low hand.
     *
     * @param hands Each player and that player's best qualifying low hand.
     * @return The players whose low hand equals the best. More than one player
     *   ties for a split.
     */
    private fun findBestLoHands(hands: List<Pair<PlayerState, EvaluatedHand>>): List<Pair<PlayerState, EvaluatedHand>> {
        val sorted = hands.sortedWith { a, b -> LoHandEvaluator.compare(a.second, b.second) }
        val best = sorted.first().second
        return sorted.filter { LoHandEvaluator.compare(it.second, best) == 0 }
    }
}
