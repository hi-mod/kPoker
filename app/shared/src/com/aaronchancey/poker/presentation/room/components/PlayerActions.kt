package com.aaronchancey.poker.presentation.room.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aaronchancey.poker.kpoker.betting.Action
import com.aaronchancey.poker.kpoker.betting.ActionRequest
import com.aaronchancey.poker.kpoker.betting.ActionType
import com.aaronchancey.poker.kpoker.betting.ShowdownActionType
import com.aaronchancey.poker.kpoker.betting.ShowdownRequest
import com.aaronchancey.poker.kpoker.betting.calculateInitialBetAmount
import com.aaronchancey.poker.kpoker.betting.calculateMinBetOrRaise
import com.aaronchancey.poker.kpoker.betting.createAction
import com.aaronchancey.poker.kpoker.betting.isAllInCappedAtPot
import com.aaronchancey.poker.kpoker.player.ChipAmount
import com.aaronchancey.poker.kpoker.player.PlayerId
import com.aaronchancey.poker.presentation.room.PreActionType
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource
import poker.composeapp.generated.resources.Res
import poker.composeapp.generated.resources.showdownActionCollect
import poker.composeapp.generated.resources.showdownActionMuck
import poker.composeapp.generated.resources.showdownActionShow
import poker.composeapp.generated.resources.wagerActionAllIn
import poker.composeapp.generated.resources.wagerActionBet
import poker.composeapp.generated.resources.wagerActionCall
import poker.composeapp.generated.resources.wagerActionCheck
import poker.composeapp.generated.resources.wagerActionFold
import poker.composeapp.generated.resources.wagerActionPot
import poker.composeapp.generated.resources.wagerActionRaise

/**
 * Shows the controls that [controls] selects.
 *
 * @param controls The set of controls to show
 * @param onAction Called when the player selects a betting action or a showdown action
 * @param onSelectPreAction Called with the selected pre-action, or null when the player clears it
 */
@Composable
internal fun PlayerActions(
    modifier: Modifier = Modifier,
    controls: ActionControlsState,
    onAction: (Action) -> Unit,
    onSelectPreAction: (PreActionType?) -> Unit,
) {
    when (controls) {
        ActionControlsState.None -> Unit
        is ActionControlsState.Betting -> ActionButtons(
            modifier = modifier,
            playerChips = controls.chips,
            availableActions = controls.request,
            isLoading = controls.enabled.not(),
            onPerformAction = onAction,
        )
        is ActionControlsState.PreActions -> PreActionCheckboxes(
            modifier = modifier,
            selectedPreAction = controls.selected,
            onSelectPreAction = onSelectPreAction,
        )
        is ActionControlsState.Showdown -> Showdown(
            modifier = modifier,
            playerId = controls.request.playerId,
            showdownRequest = controls.request,
            onPerformAction = onAction,
        )
    }
}

/** The minimum width that holds four action buttons and the compact bet input in one row. */
private val SingleRowMinWidth = 480.dp

/**
 * Buttons for the valid betting actions, with an input for the bet amount.
 *
 * The bet input is next to its button. If the width is less than [SingleRowMinWidth], the bet input
 * is in its own row above the buttons.
 */
@Composable
private fun ActionButtons(
    modifier: Modifier,
    playerChips: ChipAmount,
    availableActions: ActionRequest,
    isLoading: Boolean,
    onPerformAction: (Action) -> Unit,
) {
    var betAmount by remember(availableActions) {
        mutableDoubleStateOf(availableActions.calculateInitialBetAmount())
    }

    val spacing = LocalControlSizes.current.buttonSpacing
    BoxWithConstraints(modifier = modifier) {
        val isNarrow = maxWidth < SingleRowMinWidth

        val betInput = @Composable {
            BetAmountInput(
                isHorizontal = isNarrow,
                minDenomination = availableActions.minimumDenomination,
                rangeStart = availableActions.calculateMinBetOrRaise(),
                maximumBet = availableActions.maximumBet,
                currentAmount = betAmount,
                onAmountChange = { betAmount = it },
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (isNarrow && availableActions.validActions.any { it.isVariableAmount() }) {
                betInput()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                availableActions.validActions.forEach { actionType ->
                    ActionButton(
                        playerChips = playerChips,
                        actionType = actionType,
                        availableActions = availableActions,
                        betAmount = betAmount,
                        enabled = !isLoading,
                        onPerformAction = onPerformAction,
                    )

                    if (!isNarrow && actionType.isVariableAmount()) {
                        betInput()
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    playerChips: ChipAmount,
    actionType: ActionType,
    availableActions: ActionRequest,
    betAmount: ChipAmount,
    enabled: Boolean,
    onPerformAction: (Action) -> Unit,
) = Button(
    onClick = {
        val action = availableActions.createAction(
            actionType = actionType,
            playerChips = playerChips,
            betAmount = betAmount,
        )
        onPerformAction(action)
    },
    enabled = enabled,
) {
    val stringRes = when (actionType) {
        ActionType.FOLD -> Res.string.wagerActionFold
        ActionType.CHECK -> Res.string.wagerActionCheck
        ActionType.CALL -> Res.string.wagerActionCall
        ActionType.BET -> Res.string.wagerActionBet
        ActionType.RAISE -> Res.string.wagerActionRaise
        ActionType.ALL_IN -> {
            if (availableActions.isAllInCappedAtPot(playerChips)) Res.string.wagerActionPot else Res.string.wagerActionAllIn
        }
    }
    Text(stringResource(stringRes))
}

/**
 * Text field and slider for the bet amount.
 *
 * @param isHorizontal True to put the slider next to the text field, false to put it below
 */
@Composable
private fun BetAmountInput(
    isHorizontal: Boolean,
    minDenomination: ChipAmount,
    rangeStart: ChipAmount,
    maximumBet: ChipAmount,
    currentAmount: ChipAmount,
    onAmountChange: (ChipAmount) -> Unit,
) {
    val safeMinimum = minOf(rangeStart, maximumBet)
    val safeDenomination = if (minDenomination > 0.0) minDenomination else 0.1

    val steps = if (maximumBet > safeMinimum) {
        maxOf(0, ((maximumBet - safeMinimum) / safeDenomination).toInt() - 1)
    } else {
        0
    }

    val textFieldState = rememberTextFieldState(currentAmount.toString())
    val valueRange = safeMinimum.toFloat()..maximumBet.toFloat()

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collectLatest { text ->
            val num = text.toFloatOrNull()
            if (num != null && num != currentAmount.toFloat() && num in valueRange) {
                onAmountChange(num.toDouble())
            }
        }
    }

    val inputWidth = LocalControlSizes.current.betInputWidth
    val amountField = @Composable {
        TextField(
            modifier = Modifier.widthIn(max = inputWidth),
            state = textFieldState,
            label = { Text("Amount") },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    val amountSlider = @Composable { modifier: Modifier ->
        val sliderState = rememberSliderState(
            value = currentAmount.toFloat(),
            steps = steps,
            trackRange = valueRange,
        )
        Slider(
            modifier = modifier,
            state = sliderState,
            onValueChange = {
                val snapped = (it / safeDenomination).roundToInt() * safeDenomination
                textFieldState.setTextAndPlaceCursorAtEnd(snapped.toString())
                onAmountChange(snapped)
                sliderState.value = snapped.toFloat()
            },
        )
    }

    if (isHorizontal) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            amountField()
            amountSlider(Modifier.weight(1f))
        }
    } else {
        Column {
            amountField()
            amountSlider(Modifier.size(width = inputWidth, height = 25.dp))
        }
    }
}

@Composable
internal fun Showdown(
    modifier: Modifier = Modifier,
    playerId: PlayerId,
    showdownRequest: ShowdownRequest,
    onPerformAction: (Action) -> Unit,
) {
    val sizes = LocalControlSizes.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(sizes.buttonSpacing),
    ) {
        showdownRequest.validActions.forEach { actionType ->
            Button(onClick = {
                val action = when (actionType) {
                    ShowdownActionType.MUCK -> Action.Muck(playerId)
                    ShowdownActionType.SHOW -> Action.Show(playerId)
                    ShowdownActionType.COLLECT -> Action.Collect(playerId)
                }
                onPerformAction(action)
            }) {
                Text(
                    stringResource(
                        when (actionType) {
                            ShowdownActionType.COLLECT -> Res.string.showdownActionCollect
                            ShowdownActionType.MUCK -> Res.string.showdownActionMuck
                            ShowdownActionType.SHOW -> Res.string.showdownActionShow
                        },
                    ),
                )
            }
        }
    }
}

private fun ActionType.isVariableAmount(): Boolean = this == ActionType.BET || this == ActionType.RAISE
