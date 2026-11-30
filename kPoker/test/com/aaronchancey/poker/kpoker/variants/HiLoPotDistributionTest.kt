package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.core.EvaluatedHand
import com.aaronchancey.poker.kpoker.core.HandRank
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.game.Winner
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.Pot
import com.aaronchancey.poker.kpoker.player.PotManager
import com.aaronchancey.poker.kpoker.player.Table
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Characterization tests for the Hi-Lo pot split in [OmahaStrategy.awardPotHiLoManual].
 *
 * The split logic has three distinct rules per pot: split the high half, split
 * the low half, and award the low half to the high winners when no eligible low
 * winner contests the pot ("Hi scoops"). A single uniform transform cannot model
 * all three. These tests fix the exact amounts and `potType` labels, so a later
 * refactor keeps the same payouts. The "Hi scoops" side-pot case also guards
 * money conservation: every chip in the pots must reach a [Winner].
 */
class HiLoPotDistributionTest {

    private val strategy = OmahaStrategy(ShowdownOpsImpl(), GameVariant.OMAHA_HI_LO)

    private fun player(id: String) = PlayerState(Player(id, id.uppercase()), chips = 0.0)

    private fun hand() = EvaluatedHand(rank = HandRank.ONE_PAIR, cards = emptyList())

    private fun stateWith(vararg pots: Pot) = GameState(
        table = Table.create("1", "Test", 6),
        variant = GameVariant.OMAHA_HI_LO,
        potManager = PotManager(pots.toList()),
    )

    private fun List<Winner>.by(playerId: String, potType: String): Winner? = singleOrNull { it.playerId == playerId && it.potType == potType }

    @Test
    fun oneHighOneLowSplitTheSinglePot() {
        val hi = player("p1")
        val lo = player("p2")
        val state = stateWith(Pot(amount = 100.0, eligiblePlayerIds = setOf(hi.player.id, lo.player.id)))

        val winners = strategy.awardPotHiLoManual(state, listOf(hi to hand()), listOf(lo to hand()))

        assertEquals(2, winners.size)
        assertEquals(50.0, winners.by("p1", "main-hi")?.amount)
        assertEquals(50.0, winners.by("p2", "main-lo")?.amount)
        assertTrue(winners.by("p2", "main-lo")!!.handDescription.startsWith("Lo: "))
        assertEquals(100.0, winners.sumOf { it.amount })
    }

    @Test
    fun tiedHighWithNoLowSplitsTheWholePot() {
        val a = player("p1")
        val b = player("p2")
        val state = stateWith(Pot(amount = 100.0, eligiblePlayerIds = setOf(a.player.id, b.player.id)))

        val winners = strategy.awardPotHiLoManual(state, listOf(a to hand(), b to hand()), emptyList())

        assertEquals(2, winners.size)
        assertEquals(50.0, winners.by("p1", "main-hi")?.amount)
        assertEquals(50.0, winners.by("p2", "main-hi")?.amount)
        assertEquals(100.0, winners.sumOf { it.amount })
    }

    @Test
    fun onePlayerScoopsHighAndLowGetsTwoRows() {
        val p = player("p1")
        val state = stateWith(Pot(amount = 100.0, eligiblePlayerIds = setOf(p.player.id)))

        val winners = strategy.awardPotHiLoManual(state, listOf(p to hand()), listOf(p to hand()))

        assertEquals(2, winners.size)
        assertEquals(50.0, winners.by("p1", "main-hi")?.amount)
        assertEquals(50.0, winners.by("p1", "main-lo")?.amount)
        assertEquals(100.0, winners.sumOf { it.amount })
    }

    /**
     * The high winner is eligible for both pots. The low winner only contests the
     * main pot. The side pot has a low half but no eligible low winner, so the
     * high winner takes it ("Hi scoops"). No chips may disappear.
     */
    @Test
    fun hiScoopsTheSidePotLowHalfWhenNoLowIsEligible() {
        val hi = player("p1")
        val other = player("p2")
        val lo = player("p3")

        val mainPot = Pot(
            amount = 90.0,
            eligiblePlayerIds = setOf(hi.player.id, other.player.id, lo.player.id),
            isMain = true,
        )
        val sidePot = Pot(
            amount = 60.0,
            eligiblePlayerIds = setOf(hi.player.id, other.player.id),
            isMain = false,
        )
        val state = stateWith(mainPot, sidePot)

        val winners = strategy.awardPotHiLoManual(state, listOf(hi to hand()), listOf(lo to hand()))

        // Main pot: hi takes 45, lo takes 45.
        assertEquals(45.0, winners.by("p1", "main-hi")?.amount)
        assertEquals(45.0, winners.by("p3", "main-lo")?.amount)

        // Side pot: hi takes its high half, then scoops the low half nobody else can win.
        assertEquals(30.0, winners.by("p1", "side-hi")?.amount)
        val scoop = winners.by("p1", "side")
        assertNotNull(scoop, "Hi must scoop the side-pot low half")
        assertEquals(30.0, scoop.amount)
        assertEquals("Hi scoops", scoop.handDescription)

        // Money conservation: every chip in both pots reaches a winner.
        assertEquals(150.0, winners.sumOf { it.amount })
    }
}
