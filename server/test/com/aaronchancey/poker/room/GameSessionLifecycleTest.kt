package com.aaronchancey.poker.room

import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.game.GameVariant
import com.aaronchancey.poker.shared.message.ServerMessage
import com.aaronchancey.poker.ws.ConnectionManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Tests the event-broadcast lifecycle of [GameSession].
 *
 * The room builds and initializes its game eagerly, but it starts the event
 * collector only when a caller invokes [GameSession.start]. These tests confirm
 * both halves of that contract.
 *
 * The room runs its collector on an injected [CoroutineScope]. Each test passes
 * a scope on an `UnconfinedTestDispatcher`, so the collector starts eagerly and
 * forwards each game event without real-time waits. Each test cancels the scope
 * at the end to stop the collector.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameSessionLifecycleTest {

    private fun buildRoom(connectionManager: ConnectionManager, scope: CoroutineScope): GameSession = GameSession(
        config = RoomConfig(
            roomId = "room-1",
            roomName = "Test Room",
            maxPlayers = 2,
            variant = GameVariant.TEXAS_HOLDEM,
            limitType = LimitType.NO_LIMIT,
        ),
        connectionManager = connectionManager,
        clock = Clock.System,
        handHistoryStore = mockk(relaxed = true),
        scope = scope,
    )

    /**
     * Plays one hand start on a fresh room and returns the broadcast count.
     *
     * The helper calls [GameSession.start] [startCalls] times, seats two
     * players, and starts one hand. It counts each [ConnectionManager.broadcast]
     * call through a stub on a relaxed mock.
     *
     * @param startCalls the number of [GameSession.start] calls before the hand.
     * @return the number of [ConnectionManager.broadcast] calls the hand made.
     */
    private suspend fun TestScope.countBroadcastsForOneHand(startCalls: Int): Int {
        val roomScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val connectionManager = mockk<ConnectionManager>(relaxed = true)
        var broadcastCount = 0
        coEvery { connectionManager.broadcast(any(), any()) } answers { broadcastCount++ }
        val room = buildRoom(connectionManager, roomScope)

        repeat(startCalls) { room.start() }

        seatTwoPlayers(room)
        val started = room.startHandIfReady()
        assertTrue(started, "Hand must start with two seated players")
        advanceUntilIdle()

        roomScope.cancel()
        return broadcastCount
    }

    /** Seats two players with chips, so a hand can start. */
    private suspend fun seatTwoPlayers(room: GameSession) {
        val seatOne = room.seatPlayer(playerId = "player-1", playerName = "Player 1", seatNumber = 1, buyIn = 100.0)
        val seatTwo = room.seatPlayer(playerId = "player-2", playerName = "Player 2", seatNumber = 2, buyIn = 100.0)
        assertTrue(seatOne.isSuccess, "Seat 1 must succeed")
        assertTrue(seatTwo.isSuccess, "Seat 2 must succeed")
    }

    @Test
    fun `does not broadcast before start`() = runTest {
        val roomScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val connectionManager = mockk<ConnectionManager>(relaxed = true)
        val room = buildRoom(connectionManager, roomScope)

        seatTwoPlayers(room)
        val started = room.startHandIfReady()
        assertTrue(started, "Hand must start with two seated players")
        advanceUntilIdle()

        // The event collector never started, so no listener forwarded the events.
        coVerify(exactly = 0) { connectionManager.broadcast(any(), any()) }
        coVerify(exactly = 0) { connectionManager.sendTo(any(), any(), any<ServerMessage>()) }

        roomScope.cancel()
    }

    @Test
    fun `broadcasts after start`() = runTest {
        val roomScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val connectionManager = mockk<ConnectionManager>(relaxed = true)
        val room = buildRoom(connectionManager, roomScope)

        seatTwoPlayers(room)
        room.start() // The collector starts eagerly and registers its listener.

        val started = room.startHandIfReady()
        assertTrue(started, "Hand must start with two seated players")
        advanceUntilIdle() // The collector forwards the hand events.

        coVerify(atLeast = 1) { connectionManager.broadcast(any(), any()) }

        roomScope.cancel()
    }

    @Test
    fun `start is idempotent`() = runTest {
        // One start() run sets the baseline broadcast count for a single collector.
        val singleStartBroadcasts = countBroadcastsForOneHand(startCalls = 1)
        // Three start() calls must register only one collector, so the count stays the same.
        val threeStartBroadcasts = countBroadcastsForOneHand(startCalls = 3)

        assertTrue(singleStartBroadcasts > 0, "A single start must broadcast the hand events")
        assertEquals(
            expected = singleStartBroadcasts,
            actual = threeStartBroadcasts,
            message = "Repeated start() must not add collectors or duplicate broadcasts",
        )
    }
}
