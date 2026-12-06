package com.aaronchancey.poker.room

/**
 * Builds the JSON of a saved room with two empty seats.
 *
 * The content matches the schema that [com.aaronchancey.poker.persistence.PersistenceManager]
 * reads. Tests write this to a file to stand in for an external save.
 */
internal fun roomJson(roomId: String, roomName: String): String = """
    {
        "roomId": "$roomId",
        "roomName": "$roomName",
        "minDenomination": 0.1,
        "maxPlayers": 2,
        "smallBlind": 1,
        "bigBlind": 2,
        "ante": 1,
        "minBuyIn": 40,
        "maxBuyIn": 200,
        "variant": "TEXAS_HOLDEM",
        "limitType": "NO_LIMIT",
        "gameState": {
            "table": {
                "id": "table-$roomId",
                "name": "Table $roomId",
                "seats": [
                    { "number": 1, "playerState": null },
                    { "number": 2, "playerState": null }
                ],
                "maxPlayers": 2
            },
            "phase": "WAITING",
            "potManager": { "pots": [] },
            "dealerSeatNumber": 1
        }
    }
""".trimIndent()
