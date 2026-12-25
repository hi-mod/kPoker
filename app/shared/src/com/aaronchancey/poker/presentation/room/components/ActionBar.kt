package com.aaronchancey.poker.presentation.room.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.equity.ActionEv
import com.aaronchancey.poker.kpoker.game.GamePhase
import com.aaronchancey.poker.kpoker.game.GameState
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerState
import com.aaronchancey.poker.kpoker.player.PlayerStatus
import com.aaronchancey.poker.presentation.room.PreActionType
import com.aaronchancey.poker.presentation.room.RoomUiState

/**
 * Everything that [ActionBar] shows for the local player.
 *
 * @property controls The controls that the player can use now
 * @property sitOutState The state of the sit-out checkbox
 * @property handDescription Text for the current hand strength, or an empty string
 * @property actionEv Equity and expected values for the current hand, or null if unavailable
 */
internal data class ActionBarState(
    val controls: ActionControlsState,
    val sitOutState: SitOutState,
    val handDescription: String,
    val actionEv: ActionEv?,
)

/**
 * State of the sit-out checkbox.
 *
 * @property isSittingOut True if the player sits out now, or will sit out after this hand
 * @property isInHand True if the player is in the current hand
 */
internal data class SitOutState(val isSittingOut: Boolean, val isInHand: Boolean)

/** The controls that the action bar shows. Only one set of controls is possible at a time. */
internal sealed interface ActionControlsState {
    /** The player has nothing to select. */
    data object None : ActionControlsState

    /** It is the turn of the player to bet. */
    data class Betting(val request: ActionRequest, val chips: ChipAmount, val enabled: Boolean) : ActionControlsState

    /** The player must show, muck, or collect. */
    data class Showdown(val request: ShowdownRequest) : ActionControlsState

    /** The player is in the hand and waits for the turn. */
    data class PreActions(val selected: PreActionType?) : ActionControlsState
}

/** Returns the action bar state for the local player, or null if the local player has no seat. */
internal fun RoomUiState.toActionBarState(): ActionBarState? {
    val game = gameState ?: return null
    val me = playerId?.let { game.table.getPlayerSeat(it) }?.playerState ?: return null
    return ActionBarState(
        controls = toControlsState(game, me),
        sitOutState = SitOutState(
            isSittingOut = me.isSittingOut || me.sitOutNextHand,
            isInHand = me.isInHand,
        ),
        handDescription = handDescription,
        actionEv = actionEv,
    )
}

/** Selects the controls for the local player [me] from the turn, the server requests, and the game phase. */
private fun RoomUiState.toControlsState(game: GameState, me: PlayerState): ActionControlsState {
    val isMyTurn = game.currentActor?.player?.id == playerId
    val request = availableActions?.takeIf { it.playerId == playerId }
    val myShowdown = showdown?.takeIf { it.playerId == playerId }

    return when {
        isMyTurn && myShowdown != null -> ActionControlsState.Showdown(myShowdown)
        isMyTurn && request != null && !me.hasActed -> ActionControlsState.Betting(request, me.chips, enabled = !isLoading)
        !isMyTurn && me.isInHand && canShowPreActions(game.phase, showdown) -> ActionControlsState.PreActions(selectedPreAction)
        else -> ActionControlsState.None
    }
}

private val PlayerState.isInHand: Boolean
    get() = status == PlayerStatus.ACTIVE || status == PlayerStatus.ALL_IN

/**
 * Bottom action bar displaying player actions, pre-action checkboxes, and hand description.
 *
 * [LocalControlSizes] selects the arrangement. The wide arrangement is one row. The compact arrangement is:
 *
 * ```
 * ┌──────────────────────────────┐
 * │  PlayerActions / PreActions  │
 * │  [SitOut]     HandDesc / EV  │
 * └──────────────────────────────┘
 * ```
 *
 * @param state The content to show
 * @param onAction Called when the player selects a betting action or a showdown action
 * @param onSelectPreAction Called with the selected pre-action, or null when the player clears it
 * @param onToggleSitOut Called when the player changes the sit-out checkbox
 */
@Composable
internal fun ActionBar(
    modifier: Modifier = Modifier,
    state: ActionBarState,
    onAction: (Action) -> Unit,
    onSelectPreAction: (PreActionType?) -> Unit,
    onToggleSitOut: () -> Unit,
) {
    val controls = @Composable {
        PlayerActions(
            controls = state.controls,
            onAction = onAction,
            onSelectPreAction = onSelectPreAction,
        )
    }
    val sitOut = @Composable {
        SitOutToggle(state = state.sitOutState, onToggle = onToggleSitOut)
    }
    val handInfo = @Composable {
        HandInfo(handDescription = state.handDescription, actionEv = state.actionEv)
    }

    if (LocalControlSizes.current.isCompact) {
        CompactActionBar(
            modifier = modifier,
            controls = controls,
            sitOut = sitOut,
            handInfo = handInfo,
        )
    } else {
        WideActionBar(
            modifier = modifier,
            controls = controls,
            sitOut = sitOut,
            handInfo = handInfo,
        )
    }
}

/** Puts all content in one row. */
@Composable
private fun WideActionBar(
    modifier: Modifier,
    controls: @Composable () -> Unit,
    sitOut: @Composable () -> Unit,
    handInfo: @Composable () -> Unit,
) = Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
) {
    controls()
    Spacer(Modifier.weight(1f))
    sitOut()
    Spacer(Modifier.weight(1f))
    handInfo()
}

/** Puts the controls above a row with the sit-out checkbox and the hand information. */
@Composable
private fun CompactActionBar(
    modifier: Modifier,
    controls: @Composable () -> Unit,
    sitOut: @Composable () -> Unit,
    handInfo: @Composable () -> Unit,
) = Column(
    modifier = modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    controls()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        sitOut()
        Spacer(Modifier.weight(1f))
        handInfo()
    }
}

/** Hand strength text above the equity text. Shows nothing for the parts that are unavailable. */
@Composable
private fun HandInfo(
    handDescription: String,
    actionEv: ActionEv?,
) = Column(horizontalAlignment = Alignment.End) {
    if (handDescription.isNotEmpty()) {
        Text(
            text = handDescription,
            maxLines = if (LocalControlSizes.current.isCompact) 1 else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
        )
    }
    actionEv?.let { EvDisplay(actionEv = it) }
}

/**
 * Pre-action checkboxes shown when it's NOT the player's turn.
 * Selecting a checkbox queues an action for auto-submission when the turn arrives.
 */
@Composable
internal fun PreActionCheckboxes(
    modifier: Modifier = Modifier,
    selectedPreAction: PreActionType?,
    onSelectPreAction: (PreActionType?) -> Unit,
) {
    val sizes = LocalControlSizes.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(sizes.buttonSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreActionType.entries.forEach { preAction ->
            val isSelected = selectedPreAction == preAction
            Checkbox(
                checked = isSelected,
                onCheckedChange = { checked ->
                    onSelectPreAction(if (checked) preAction else null)
                },
            )
            Text(preAction.label(isMobile = sizes.isCompact))
        }
    }
}

/**
 * Checkbox to sit out or to sit back in.
 *
 * The label is "Sit Out Next Hand" when the player is in a hand. It is "Sit Out" between hands and
 * in the compact layout.
 */
@Composable
private fun SitOutToggle(
    state: SitOutState,
    onToggle: () -> Unit,
) {
    val isCompact = LocalControlSizes.current.isCompact
    val label = if (state.isInHand && !isCompact) "Sit Out Next Hand" else "Sit Out"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.isSittingOut,
            onCheckedChange = { onToggle() },
        )
        Text(label)
    }
}

/**
 * Displays equity percentage and call/check EV inline.
 * Positive EV is shown in tertiary color, negative in error color.
 */
@Composable
private fun EvDisplay(actionEv: ActionEv) {
    val isMobile = LocalControlSizes.current.isCompact
    val equityPct = (actionEv.equity * 100).toInt()
    val callEv = actionEv.callEv
    val checkEv = actionEv.checkEv

    val text = if (isMobile) {
        val evPart = when {
            callEv != null -> " | C: ${formatEv(callEv)}"
            checkEv != null -> " | X: ${formatEv(checkEv)}"
            else -> ""
        }
        "Eq: $equityPct%$evPart"
    } else {
        val evPart = when {
            callEv != null -> " | Call EV: ${formatEv(callEv)}"
            checkEv != null -> " | Check EV: ${formatEv(checkEv)}"
            else -> ""
        }
        "Equity: $equityPct%$evPart"
    }

    val evValue = callEv ?: checkEv
    val evColor = when {
        evValue == null -> MaterialTheme.colorScheme.onSurface
        evValue >= 0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = evColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun canShowPreActions(gamePhase: GamePhase, showdown: ShowdownRequest?): Boolean = showdown == null && gamePhase != GamePhase.HAND_COMPLETE && gamePhase != GamePhase.SHOWDOWN

private fun formatEv(ev: Double): String {
    val sign = if (ev >= 0) "+" else ""
    val rounded = (ev * 10).toLong() / 10.0
    return "$sign$rounded"
}

private fun PreActionType.label(isMobile: Boolean): String = when (this) {
    PreActionType.CHECK_FOLD -> if (isMobile) "C/F" else "Check/Fold"
    PreActionType.CHECK -> if (isMobile) "Chk" else "Check"
    PreActionType.CALL -> "Call"
    PreActionType.CALL_ANY -> if (isMobile) "Any" else "Call Any"
}
