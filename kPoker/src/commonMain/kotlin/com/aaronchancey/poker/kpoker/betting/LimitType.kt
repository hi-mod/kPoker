package com.aaronchancey.poker.kpoker.betting

/**
 * The betting limit of a game. This is one axis of a game setup; the poker
 * variant is the other. Any `LimitType` pairs with any variant.
 *
 * - [FIXED_LIMIT]: Bets and raises are fixed amounts.
 * - [POT_LIMIT]: The maximum bet is the current pot size.
 * - [NO_LIMIT]: A player can bet the whole stack at any time.
 */
enum class LimitType(val displayName: String) {
    FIXED_LIMIT("Limit"),
    POT_LIMIT("Pot Limit"),
    NO_LIMIT("No Limit"),
}
