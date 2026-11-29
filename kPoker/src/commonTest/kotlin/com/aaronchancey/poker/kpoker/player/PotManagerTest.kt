package com.aaronchancey.poker.kpoker.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Direct unit tests for [PotManager.collectBets].
 *
 * These tests pin the current behavior of `collectBets` before a refactor. They call the method
 * directly, without a [com.aaronchancey.poker.kpoker.game.PokerGame], so each logic path is tested
 * in isolation. The suite covers:
 * - empty and zero/negative bet maps (early returns),
 * - a single main pot from equal bets,
 * - side pots from one or more all-in players,
 * - accumulation across betting rounds (the merge-with-existing-pots step), and
 * - total chip conservation.
 */
class PotManagerTest {

    private fun bets(vararg pairs: Pair<PlayerId, ChipAmount>): Map<PlayerId, ChipAmount> = mapOf(*pairs)

    /** Sum of all chips in all pots. Use to verify no chips appear or vanish. */
    private fun PotManager.total(): ChipAmount = pots.sumOf { it.amount }

    // --- Early returns -------------------------------------------------------

    @Test
    fun emptyBetsReturnSameManager() {
        val manager = PotManager()
        val result = manager.collectBets(emptyMap())
        assertEquals(manager, result, "Empty bets must not change the pot manager")
    }

    @Test
    fun allZeroBetsReturnSameManager() {
        val manager = PotManager()
        val result = manager.collectBets(bets("p1" to 0.0, "p2" to 0.0))
        assertEquals(manager, result, "All-zero bets must not create a pot")
        assertTrue(result.pots.isEmpty())
    }

    @Test
    fun negativeBetsAreIgnored() {
        // A negative bet is not a valid contribution. It must not create a pot or appear as eligible.
        val result = PotManager().collectBets(bets("p1" to -5.0, "p2" to -1.0))
        assertTrue(result.pots.isEmpty(), "Negative bets must not create a pot")
    }

    // --- Single main pot -----------------------------------------------------

    @Test
    fun equalBetsCreateOneMainPot() {
        val result = PotManager().collectBets(bets("p1" to 10.0, "p2" to 10.0))

        assertEquals(1, result.pots.size, "Equal bets must create exactly one pot")
        val pot = result.pots.single()
        assertEquals(20.0, pot.amount)
        assertTrue(pot.isMain, "The only pot must be the main pot")
        assertEquals(setOf("p1", "p2"), pot.eligiblePlayerIds)
        assertEquals(20.0, result.total())
    }

    @Test
    fun singleBetCreatesOneMainPotWithOneEligiblePlayer() {
        val result = PotManager().collectBets(bets("p1" to 7.0))

        val pot = result.pots.single()
        assertEquals(7.0, pot.amount)
        assertTrue(pot.isMain)
        assertEquals(setOf("p1"), pot.eligiblePlayerIds)
    }

    @Test
    fun zeroBetsAmongPositiveBetsDoNotJoinThePot() {
        // p2 folded before contributing. It must not be eligible for the pot.
        val result = PotManager().collectBets(bets("p1" to 10.0, "p2" to 0.0, "p3" to 10.0))

        val pot = result.pots.single()
        assertEquals(20.0, pot.amount)
        assertEquals(setOf("p1", "p3"), pot.eligiblePlayerIds)
    }

    // --- Side pots -----------------------------------------------------------

    @Test
    fun oneShortAllInCreatesMainAndSidePot() {
        // p1 is all-in for 50. p2 and p3 each put in 100.
        val result = PotManager().collectBets(bets("p1" to 50.0, "p2" to 100.0, "p3" to 100.0))

        assertEquals(2, result.pots.size, "One short all-in must create a main pot and one side pot")

        val main = result.pots.first { it.isMain }
        assertEquals(150.0, main.amount, "Main pot = 50 from each of three players")
        assertEquals(setOf("p1", "p2", "p3"), main.eligiblePlayerIds)

        val side = result.pots.first { !it.isMain }
        assertEquals(100.0, side.amount, "Side pot = the extra 50 from each of the two deep players")
        assertEquals(setOf("p2", "p3"), side.eligiblePlayerIds)

        assertEquals(250.0, result.total())
    }

    @Test
    fun twoShortAllInsCreateThreePotLevels() {
        // Three distinct bet levels: p1 all-in 25, p2 all-in 50, p3 full 100.
        val result = PotManager().collectBets(bets("p1" to 25.0, "p2" to 50.0, "p3" to 100.0))

        assertEquals(3, result.pots.size)

        val main = result.pots.first { it.isMain }
        assertEquals(75.0, main.amount, "25 from each of three players")
        assertEquals(setOf("p1", "p2", "p3"), main.eligiblePlayerIds)

        val sidesByAmount = result.pots.filter { !it.isMain }.associateBy { it.eligiblePlayerIds }
        assertEquals(50.0, sidesByAmount.getValue(setOf("p2", "p3")).amount, "25 more from p2 and p3")
        assertEquals(50.0, sidesByAmount.getValue(setOf("p3")).amount, "50 more from p3 alone")

        assertEquals(175.0, result.total())
    }

    @Test
    fun overbetByOnePlayerGoesIntoSidePotForThatPlayerOnly() {
        // p2 bets more than p1 can match. The uncalled remainder sits in a side pot p2 alone wins.
        val result = PotManager().collectBets(bets("p1" to 10.0, "p2" to 30.0))

        val main = result.pots.first { it.isMain }
        assertEquals(20.0, main.amount)
        assertEquals(setOf("p1", "p2"), main.eligiblePlayerIds)

        val side = result.pots.first { !it.isMain }
        assertEquals(20.0, side.amount)
        assertEquals(setOf("p2"), side.eligiblePlayerIds)

        assertEquals(40.0, result.total())
    }

    // --- Accumulation across rounds (merge step) -----------------------------

    @Test
    fun secondRoundWithSameEligibleSetMergesIntoMainPot() {
        val afterRound1 = PotManager().collectBets(bets("p1" to 10.0, "p2" to 10.0))
        val afterRound2 = afterRound1.collectBets(bets("p1" to 10.0, "p2" to 10.0))

        assertEquals(1, afterRound2.pots.size, "Same eligible set across rounds must merge into one pot")
        val pot = afterRound2.pots.single()
        assertEquals(40.0, pot.amount)
        assertTrue(pot.isMain)
        assertEquals(setOf("p1", "p2"), pot.eligiblePlayerIds)
    }

    @Test
    fun secondRoundWithReducedEligibleSetCreatesSeparatePot() {
        // Pins the current merge rule: the merge keys on an exact eligiblePlayerIds match, so a
        // later round after a fold does NOT merge into the main pot; it adds a separate pot.
        val afterRound1 = PotManager().collectBets(bets("p1" to 10.0, "p2" to 10.0))
        val afterRound2 = afterRound1.collectBets(bets("p1" to 10.0)) // p2 folded, only p1 bets

        assertEquals(2, afterRound2.pots.size, "Reduced eligible set must not merge into the main pot")

        val main = afterRound2.pots.first { it.isMain }
        assertEquals(20.0, main.amount)
        assertEquals(setOf("p1", "p2"), main.eligiblePlayerIds)

        val added = afterRound2.pots.first { !it.isMain }
        assertEquals(10.0, added.amount)
        assertEquals(setOf("p1"), added.eligiblePlayerIds)

        assertEquals(30.0, afterRound2.total())
    }

    @Test
    fun betsAreNeverMoreThanTheSumOfContributions() {
        // Property-style guard across a mix of all-ins. Total pot must equal total chips put in.
        val input = bets("a" to 5.0, "b" to 5.0, "c" to 20.0, "d" to 20.0, "e" to 100.0)
        val result = PotManager().collectBets(input)
        assertEquals(input.values.sum(), result.total(), "No chips may be created or lost")
    }
}
