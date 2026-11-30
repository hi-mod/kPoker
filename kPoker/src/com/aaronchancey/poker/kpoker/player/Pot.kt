package com.aaronchancey.poker.kpoker.player

import kotlinx.serialization.Serializable

@Serializable
data class Pot(
    val amount: ChipAmount = 0.0,
    val eligiblePlayerIds: Set<PlayerId> = emptySet(),
    val isMain: Boolean = true,
) {
    fun add(amount: ChipAmount): Pot = copy(amount = this.amount + amount)

    fun removePlayer(playerId: PlayerId): Pot = copy(eligiblePlayerIds = eligiblePlayerIds - playerId)
}

@Serializable
data class PotManager(
    val pots: List<Pot> = emptyList(),
) {
    val totalPot: ChipAmount get() = pots.sumOf { it.amount }

    fun collectBets(playerBets: Map<PlayerId, ChipAmount>): PotManager {
        val positiveBets = playerBets.filterValues { it > 0 }
        if (positiveBets.isEmpty()) return this

        val levels = positiveBets.values.distinct().sorted()

        val newPots = (listOf(0.0) + levels).zipWithNext { previousLevel, level ->
            val contributors = positiveBets.filterValues { it >= level }.keys
            Pot(
                amount = (level - previousLevel) * contributors.size,
                eligiblePlayerIds = contributors,
                isMain = pots.isEmpty() && previousLevel == 0.0,
            )
        }

        val allPots = if (pots.isEmpty()) {
            newPots
        } else {
            newPots.fold(pots) { acc, newPot ->
                val index = acc.indexOfFirst { it.isMain && it.eligiblePlayerIds == newPot.eligiblePlayerIds }
                if (index >= 0) {
                    acc.mapIndexed { i, pot -> if (i == index) pot.add(newPot.amount) else pot }
                } else {
                    acc + newPot.copy(isMain = false)
                }
            }
        }

        return copy(pots = allPots)
    }

    fun removePlayer(playerId: PlayerId): PotManager = copy(pots = pots.map { it.removePlayer(playerId) })

    /**
     * Adds dead money (e.g., antes) directly to the pot without going through collectBets().
     * Dead money bypasses currentBet/totalBetThisRound tracking.
     */
    fun addDeadMoney(amount: ChipAmount, eligiblePlayerIds: Set<PlayerId>): PotManager {
        if (amount <= 0) return this

        val existingMain = pots.firstOrNull { it.isMain }
        return if (existingMain != null) {
            // Add to existing main pot, merging eligible players
            val updatedMain = existingMain.copy(
                amount = existingMain.amount + amount,
                eligiblePlayerIds = existingMain.eligiblePlayerIds + eligiblePlayerIds,
            )
            copy(pots = listOf(updatedMain) + pots.drop(1))
        } else {
            // Create new main pot
            copy(pots = listOf(Pot(amount = amount, eligiblePlayerIds = eligiblePlayerIds, isMain = true)))
        }
    }

    fun reset(): PotManager = PotManager()
}
