package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.betting.BettingStructure
import com.aaronchancey.poker.kpoker.core.CardVisibility
import com.aaronchancey.poker.kpoker.game.PokerGame
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.rake.RakeCalculator

interface PokerVariant {
    val name: String
    val holeCardCount: Int
    val usesCommunityCards: Boolean
    val minPlayers: Int
    val maxPlayers: Int
    val description: String

    /**
     * Visibility pattern for dealt hole cards.
     *
     * Each element corresponds to a card position in the deal order:
     * - [CardVisibility.PRIVATE]: Face-down, only visible to the card owner
     * - [CardVisibility.PUBLIC]: Face-up, visible to all players
     *
     * Default is all cards face-down (suitable for Hold'em, Omaha).
     * Stud variants override this with mixed patterns like [PRIVATE, PRIVATE, PUBLIC].
     */
    val dealingPattern: List<CardVisibility>
        get() = List(holeCardCount) { CardVisibility.PRIVATE }
}

data class VariantConfig(
    val variant: PokerVariant,
    val bettingStructure: BettingStructure,
)

object TexasHoldemGames {
    fun noLimit(
        smallBlind: ChipAmount,
        bigBlind: ChipAmount,
        ante: ChipAmount = 0.0,
        minDenomination: ChipAmount = 1.0,
        rakeCalculator: RakeCalculator? = null,
    ): PokerGame = PokerGame(
        bettingStructure = BettingStructure.noLimit(
            smallBlind,
            bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ),
        variantStrategy = TexasHoldemStrategy(ShowdownOpsImpl()),
        rakeCalculator = rakeCalculator,
    )

    fun potLimit(
        smallBlind: ChipAmount,
        bigBlind: ChipAmount,
        ante: ChipAmount = 0.0,
        minDenomination: ChipAmount = 1.0,
        rakeCalculator: RakeCalculator? = null,
    ): PokerGame = PokerGame(
        bettingStructure = BettingStructure.potLimit(
            smallBlind,
            bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ),
        variantStrategy = TexasHoldemStrategy(ShowdownOpsImpl()),
        rakeCalculator = rakeCalculator,
    )

    fun fixedLimit(
        smallBlind: ChipAmount,
        bigBlind: ChipAmount,
        ante: ChipAmount = 0.0,
        minDenomination: ChipAmount = 1.0,
        rakeCalculator: RakeCalculator? = null,
    ): PokerGame = PokerGame(
        BettingStructure.fixedLimit(
            smallBlind,
            bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ),
        variantStrategy = TexasHoldemStrategy(ShowdownOpsImpl()),
        rakeCalculator = rakeCalculator,
    )
}

object OmahaGames {
    fun potLimit(
        smallBlind: ChipAmount,
        bigBlind: ChipAmount,
        ante: ChipAmount = 0.0,
        minDenomination: ChipAmount = 1.0,
        rakeCalculator: RakeCalculator? = null,
    ): PokerGame = PokerGame(
        BettingStructure.potLimit(
            smallBlind,
            bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ),
        variantStrategy = OmahaStrategy(false, ShowdownOpsImpl()),
        rakeCalculator = rakeCalculator,
    )

    fun potLimitHiLo(
        smallBlind: ChipAmount,
        bigBlind: ChipAmount,
        ante: ChipAmount = 0.0,
        minDenomination: ChipAmount = 1.0,
        rakeCalculator: RakeCalculator? = null,
    ): PokerGame = PokerGame(
        BettingStructure.potLimit(
            smallBlind,
            bigBlind,
            ante = ante,
            minDenomination = minDenomination,
        ),
        variantStrategy = OmahaStrategy(true, ShowdownOpsImpl()),
        rakeCalculator = rakeCalculator,
    )
}
