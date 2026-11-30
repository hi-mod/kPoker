package com.aaronchancey.poker.kpoker.game

import com.aaronchancey.poker.kpoker.variants.GameMetaData
import com.aaronchancey.poker.kpoker.variants.OmahaHiLoMetaData
import com.aaronchancey.poker.kpoker.variants.OmahaMetaData
import com.aaronchancey.poker.kpoker.variants.OmahaStrategy
import com.aaronchancey.poker.kpoker.variants.ShowdownOpsImpl
import com.aaronchancey.poker.kpoker.variants.TexasHoldemMetaData
import com.aaronchancey.poker.kpoker.variants.TexasHoldemStrategy
import kotlinx.serialization.Serializable

@Serializable
enum class GameVariant(val gameMetaData: GameMetaData) {
    TEXAS_HOLDEM(TexasHoldemMetaData),
    OMAHA(OmahaMetaData),
    OMAHA_HI_LO(OmahaHiLoMetaData),
    ;

    companion object {
        /**
         * Builds the [VariantStrategy] for one [GameVariant]. This is the one
         * place that binds a variant to its rules, which include the Hi-Lo
         * split. The betting structure is a separate axis, so this function
         * does not use it.
         *
         * @param variant The poker variant.
         * @return The strategy that applies the variant rules at showdown.
         */
        fun strategyFor(variant: GameVariant) = when (variant) {
            TEXAS_HOLDEM -> TexasHoldemStrategy(ShowdownOpsImpl())
            OMAHA -> OmahaStrategy(ShowdownOpsImpl(), OMAHA)
            OMAHA_HI_LO -> OmahaStrategy(ShowdownOpsImpl(), OMAHA_HI_LO)
        }
    }
}
