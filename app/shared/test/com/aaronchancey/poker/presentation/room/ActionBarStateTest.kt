package com.aaronchancey.poker.presentation.room

import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.ActionType
import com.aaronchancey.poker.kpoker.betting.LimitType
import com.aaronchancey.poker.kpoker.betting.ShowdownActionType
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.equity.ActionEv
import com.aaronchancey.poker.kpoker.game.GamePhase
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.player.Player
import com.aaronchancey.poker.kpoker.player.PlayerId
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.PlayerStatus
import com.aaronchancey.poker.kpoker.player.Table
import com.aaronchancey.poker.presentation.room.components.ActionControlsState
import com.aaronchancey.poker.presentation.room.components.SitOutState
import com.aaronchancey.poker.presentation.room.components.toActionBarState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Tests for [toActionBarState]. The local player is in seat 1 and the opponent is in seat 2. */
class ActionBarStateTest {

    private val myId = "me"
    private val opponentId = "opponent"
    private val mySeat = 1
    private val opponentSeat = 2

    private val activeMe = PlayerState(Player(myId, "Alice"), chips = 80.0, status = PlayerStatus.ACTIVE)
    private val activeOpponent = PlayerState(Player(opponentId, "Bob"), chips = 60.0, status = PlayerStatus.ACTIVE)

    private fun uiState(
        me: PlayerState = activeMe,
        opponent: PlayerState = activeOpponent,
        actorSeat: Int? = mySeat,
        phase: GamePhase = GamePhase.PRE_FLOP,
    ) = RoomUiState(
        playerId = myId,
        gameState = GameState(
            table = Table.create("1", "Table", 2)
                .sitPlayer(mySeat, me)
                .sitPlayer(opponentSeat, opponent),
            phase = phase,
            currentActorSeatNumber = actorSeat,
        ),
    )

    private fun bettingRequest(playerId: PlayerId = myId) = ActionRequest(
        playerId = playerId,
        validActions = setOf(ActionType.FOLD, ActionType.CALL, ActionType.RAISE),
        minimumBet = 2.0,
        minimumRaise = 2.0,
        maximumBet = 80.0,
        amountToCall = 2.0,
        minimumDenomination = 1.0,
        bettingType = LimitType.NO_LIMIT,
    )

    private fun showdownRequest(playerId: PlayerId = myId) = ShowdownRequest(
        playerId = playerId,
        validActions = setOf(ShowdownActionType.SHOW, ShowdownActionType.MUCK),
        mustShow = false,
    )

    private fun RoomUiState.controls() = toActionBarState()?.controls

    // Local player is not at the table

    @Test
    fun noGameStateGivesNoActionBar() = assertNull(RoomUiState(playerId = myId).toActionBarState())

    @Test
    fun noPlayerIdGivesNoActionBar() = assertNull(uiState().copy(playerId = null).toActionBarState())

    @Test
    fun spectatorGetsNoActionBar() = assertNull(uiState().copy(playerId = "spectator").toActionBarState())

    // Betting

    @Test
    fun myTurnShowsBettingWithMyChips() = assertEquals(
        ActionControlsState.Betting(bettingRequest(), chips = 80.0, enabled = true),
        uiState().copy(availableActions = bettingRequest()).controls(),
    )

    @Test
    fun loadingDisablesBetting() = assertEquals(
        ActionControlsState.Betting(bettingRequest(), chips = 80.0, enabled = false),
        uiState().copy(availableActions = bettingRequest(), isLoading = true).controls(),
    )

    @Test
    fun myTurnWithoutRequestShowsNothing() = assertEquals(ActionControlsState.None, uiState().controls())

    @Test
    fun requestForOpponentShowsNothingOnMyTurn() = assertEquals(
        ActionControlsState.None,
        uiState().copy(availableActions = bettingRequest(opponentId)).controls(),
    )

    @Test
    fun bettingIsHiddenAfterIAct() = assertEquals(
        ActionControlsState.None,
        uiState(me = activeMe.copy(hasActed = true)).copy(availableActions = bettingRequest()).controls(),
    )

    // Showdown

    @Test
    fun myShowdownRequestShowsShowdown() = assertEquals(
        ActionControlsState.Showdown(showdownRequest()),
        uiState(phase = GamePhase.SHOWDOWN).copy(showdown = showdownRequest()).controls(),
    )

    @Test
    fun showdownHasPriorityOverBetting() = assertEquals(
        ActionControlsState.Showdown(showdownRequest()),
        uiState(phase = GamePhase.SHOWDOWN)
            .copy(showdown = showdownRequest(), availableActions = bettingRequest())
            .controls(),
    )

    @Test
    fun opponentShowdownShowsNothing() = assertEquals(
        ActionControlsState.None,
        uiState(actorSeat = opponentSeat, phase = GamePhase.SHOWDOWN)
            .copy(showdown = showdownRequest(opponentId))
            .controls(),
    )

    // Pre-actions

    @Test
    fun opponentTurnShowsSelectedPreAction() = assertEquals(
        ActionControlsState.PreActions(PreActionType.CALL),
        uiState(actorSeat = opponentSeat).copy(selectedPreAction = PreActionType.CALL).controls(),
    )

    @Test
    fun preActionsShowOnlyWhenPlayerIsInHand() = assertEquals(
        setOf(PlayerStatus.ACTIVE, PlayerStatus.ALL_IN),
        PlayerStatus.entries.filterTo(mutableSetOf()) { status ->
            uiState(me = activeMe.copy(status = status), actorSeat = opponentSeat)
                .controls() is ActionControlsState.PreActions
        },
    )

    @Test
    fun preActionsAreHiddenWhenHandEnds() = listOf(GamePhase.SHOWDOWN, GamePhase.HAND_COMPLETE).forEach { phase ->
        assertEquals(
            ActionControlsState.None,
            uiState(actorSeat = opponentSeat, phase = phase).controls(),
            "Phase $phase",
        )
    }

    // Sit-out toggle and hand information

    @Test
    fun sitOutIsClearForActivePlayer() = assertEquals(
        SitOutState(isSittingOut = false, isInHand = true),
        uiState().toActionBarState()?.sitOutState,
    )

    @Test
    fun sitOutIsSetForPlayerWhoSitsOut() = assertEquals(
        SitOutState(isSittingOut = true, isInHand = false),
        uiState(me = activeMe.copy(status = PlayerStatus.SITTING_OUT)).toActionBarState()?.sitOutState,
    )

    /** The player stays in the current hand, but the checkbox must show the selection. */
    @Test
    fun sitOutIsSetWhenPlayerSelectsSitOutNextHand() = assertEquals(
        SitOutState(isSittingOut = true, isInHand = true),
        uiState(me = activeMe.copy(sitOutNextHand = true)).toActionBarState()?.sitOutState,
    )

    @Test
    fun sitOutIgnoresOpponentWhoActs() = assertEquals(
        SitOutState(isSittingOut = false, isInHand = true),
        uiState(
            opponent = activeOpponent.copy(sitOutNextHand = true),
            actorSeat = opponentSeat,
        ).toActionBarState()?.sitOutState,
    )

    /** No player acts between hands, but the player must still be able to sit out. */
    @Test
    fun sitOutIsAvailableBetweenHands() = assertEquals(
        SitOutState(isSittingOut = false, isInHand = false),
        uiState(
            me = activeMe.copy(status = PlayerStatus.WAITING),
            actorSeat = null,
            phase = GamePhase.WAITING,
        ).toActionBarState()?.sitOutState,
    )

    @Test
    fun handInformationIsCopied() {
        val actionEv = ActionEv(equity = 0.6, callEv = 3.0)

        val state = uiState().copy(handDescription = "Pair of Aces", actionEv = actionEv).toActionBarState()

        assertEquals("Pair of Aces" to actionEv, state?.handDescription to state?.actionEv)
    }
}
