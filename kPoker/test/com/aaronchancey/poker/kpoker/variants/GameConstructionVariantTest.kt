package com.aaronchancey.poker.kpoker.variants

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.kpoker.game.PokerGame.Companion.gameFor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Guards the variant identity of games built by [PokerGame.gameFor].
 *
 * `gameFor` composes two axes: the [GameVariant] sets the strategy and the
 * [LimitType] sets the betting structure. A routing mistake can bind a variant
 * to the wrong strategy. Then a Hi-Lo game runs without the low split, or a
 * plain game splits the pot. [PokerGame.gameVariant] reports the strategy's own
 * identity, so each test asserts that the game runs the variant that the caller
 * asked for.
 */
class GameConstructionVariantTest {

    private val smallBlind = 1.0
    private val bigBlind = 2.0

    @Test
    fun `omaha fixed limit builds a plain omaha game, not hi-lo`() {
        val game = gameFor(
            variant = GameVariant.OMAHA,
            limitType = LimitType.FIXED_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            minDenomination = 1.0,
        )

        assertEquals(
            GameVariant.OMAHA,
            game.gameVariant,
            "Fixed-limit Omaha must run as plain Omaha. A Hi-Lo result means " +
                "strategyFor binds OMAHA to the wrong strategy.",
        )
    }

    @Test
    fun `omaha pot limit builds a plain omaha game`() {
        val game = gameFor(
            variant = GameVariant.OMAHA,
            limitType = LimitType.POT_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            minDenomination = 1.0,
        )

        assertEquals(GameVariant.OMAHA, game.gameVariant)
    }

    @Test
    fun `omaha pot limit hi-lo builds a hi-lo game`() {
        val game = gameFor(
            variant = GameVariant.OMAHA_HI_LO,
            limitType = LimitType.POT_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            minDenomination = 1.0,
        )

        assertEquals(GameVariant.OMAHA_HI_LO, game.gameVariant)
    }

    @Test
    fun `texas holdem fixed limit builds a holdem game`() {
        val game = gameFor(
            variant = GameVariant.TEXAS_HOLDEM,
            limitType = LimitType.FIXED_LIMIT,
            smallBlind = smallBlind,
            bigBlind = bigBlind,
            minDenomination = 1.0,
        )

        assertEquals(GameVariant.TEXAS_HOLDEM, game.gameVariant)
    }

    @Test
    fun `every variant and limit pair builds in the engine`() {
        GameVariant.entries.forEach { variant ->
            LimitType.entries.forEach { limitType ->
                val game = gameFor(
                    variant = variant,
                    limitType = limitType,
                    smallBlind = smallBlind,
                    bigBlind = bigBlind,
                    minDenomination = 1.0,
                )

                assertEquals(
                    variant,
                    game.gameVariant,
                    "The engine must build $variant with $limitType. The house policy " +
                        "that blocks No-Limit Omaha lives in the server, not here, so no " +
                        "pair throws at this layer.",
                )
            }
        }
    }
}
