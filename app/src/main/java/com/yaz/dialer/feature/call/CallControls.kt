/*
 * Parts of this file (the button grid, updateButtonStates, CheckableLabeledButton, ButtonChooser and its mappings,
 * CallButtonPresenter's rules) are ported from LineageOS Dialer:
 * Copyright (C) 2016-2017 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.yaz.dialer.feature.call

import android.telephony.TelephonyManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.DropdownMenuItemContent
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.SelectableDropdownMenuItem
import com.yaz.dialer.ui.component.ReadableMinSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.round
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.customColors
import kotlinx.coroutines.delay
import kotlin.math.hypot

/** How a control answers when it is turned on or used. */
enum class ControlMotion { NONE, TURN, WAVES }

/**
 * One button of the call, as the screen offers it: what it shows, whether it is on, whether it can be used, what
 * it does. The chooser below decides which of them take a pill and which go into More.
 */
private class CallButton(
    val icon: ImageVector,
    val label: String,
    val on: Boolean,
    val enabled: Boolean,
    // The button's content description, as its controller sets it (ButtonController's checkedDescription and
    // uncheckedDescription, the label when it gives none).
    val description: String = label,
    val motion: ControlMotion = ControlMotion.NONE,
    val onLongPress: (() -> Unit)? = null,
    val extra: @Composable () -> Unit = {},
    val onClick: () -> Unit
)

/**
 * Info about how a "Speaker" button should be displayed, LineageOS's SpeakerButtonInfo (Apache-2.0), read from the
 * call's routes: with Bluetooth among them the button is checked and names the route in use (the device's name when
 * known), else it is the speaker's, checked when the speaker is on.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/speakerbuttonlogic/SpeakerButtonInfo.java#SpeakerButtonInfo
 * not ported: IconSize, SIZE_24_DP, SIZE_36_DP (platform: one vector icon scales)
 * not ported: BluetoothUtil.getAliasName (in app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#AudioRoute)
 */
private class SpeakerButtonInfo(audioState: CallsState) {
    val icon: ImageVector
    val contentDescription: String
    val label: String
    val nonBluetoothMode: Boolean
    val isChecked: Boolean
    var deviceName: String? = null

    init {
        val route = audioState.route?.kind
        if (audioState.routes.any { it.kind == AudioRoute.Kind.BLUETOOTH }) {
            nonBluetoothMode = false
            isChecked = true

            if (route == AudioRoute.Kind.BLUETOOTH) {
                icon = AppIcons.Bluetooth
                contentDescription = "Bluetooth"
                label = "Bluetooth"
                deviceName = audioState.route.label
            } else if (route == AudioRoute.Kind.SPEAKER) {
                icon = AppIcons.Speaker
                contentDescription = "Speaker"
                label = "Speaker"
            } else if (route == AudioRoute.Kind.WIRED) {
                icon = AppIcons.Headset
                contentDescription = "Wired headset"
                label = "Wired headset"
            } else {
                // quantum_ic_phone_in_talk: the handset
                icon = AppIcons.Call
                contentDescription = "Handset earpiece"
                label = "Phone"
            }
        } else {
            nonBluetoothMode = true
            isChecked = route == AudioRoute.Kind.SPEAKER
            label = "Speaker"
            icon = AppIcons.Speaker
            contentDescription = "Speaker"
        }
    }
}

/**
 * The controls of a call, LineageOS InCallUI's button grid (Apache-2.0, The Android Open Source Project): three
 * columns of equal weight, two rows, a CheckableLabeledButton in each cell (incall_button_grid.xml's GridLayout,
 * columnCount 3, layout_columnWeight 1, the second row incall_button_vertical_padding below the first), inside the
 * window's horizontal margin. Which button takes which cell is InCallButtonGridFragment's updateButtonStates: the
 * allowed buttons and the disabled ones among them handed to the ButtonChooser of the call's network for
 * incall_num_rows (2) times BUTTONS_PER_ROW cells, each placed button in its cell in the chooser's order, a cell left
 * over kept in its place, empty (INVISIBLE). Buttons the chooser leaves out while enabled go to More, which then takes
 * the last cell. Hang up is CallScreen's, under the grid. The buttons rise one after the other when the screen opens.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/layout/incall_button_grid.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/values-w260dp-h580dp/dimens.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/InCallButtonGridFragment.java#updateButtonStates
 * not ported: onCreate, onCreateView, onViewCreated, onDestroyView, OnButtonGridCreatedListener, newInstance (the
 * fragment's life: the grid is composed here), onInCallScreenDialpadVisibilityChange (the keypad replaces the grid,
 * which leaves the composition and the accessibility tree with it), ButtonController.setButton (each CallButton carries
 * its own state and action)
 *
 * The buttons and their rules are CallButtonPresenter's updateButtonsState: Swap (the conference swap) or Hold, never
 * both, Hold only when the call can hold; Add call always shown, enabled only when another call can be added; Merge when
 * the call can merge; Mute when it can; Keypad and Audio always. A second call held behind is the model's
 * SWITCH_TO_SECONDARY button, "Swap" too (its SwitchToSecondaryController's label).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallButtonPresenter.java#updateButtonsState
 * not ported: showUpgradeToVideo, showDowngradeToAudio, BUTTON_SWITCH_CAMERA, showPauseVideo (a video call has its own
 * screen, VideoControls; its camera buttons go into More here), showCallRecordOption, CallRecorder (no app can record
 * a call), showSwapSim, otherAccount (Telecom offers the SIM before the call), showUpgradeToRtt (no RTT screen),
 * hasVideoCallCapabilities, isDowngradeToAudioSupported, LogUtil
 */
@Composable
fun CallControls(
    state: CallsState,
    call: CallInfo,
    actions: CallStore,
    onKeypad: () -> Unit,
    onAddCall: () -> Unit
) {
    var routes by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    val route = state.route
    val held = call.phase == CallPhase.HOLDING
    val camera by actions.camera.collectAsState()

    // The chooser of the call's network: the voice network type and phone type of the call's SIM, Wi-Fi from the call.
    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/ButtonChooserFactory.java#newButtonChooser
    val context = LocalContext.current
    val chooser = remember(call.subId, call.wifi) {
        val manager = context.getSystemService(TelephonyManager::class.java)
        val sim = if (call.subId >= 0) runCatching { manager.createForSubscriptionId(call.subId) }.getOrNull() ?: manager else manager
        newButtonChooser(
            voiceNetworkType = runCatching { sim.voiceNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN),
            isWiFi = call.wifi,
            phoneType = sim.phoneType
        )
    }

    // The buttons and their rules, as they were (moved from this CallControls):
    // https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControls
    val buttons = linkedMapOf<Int, CallButton>()
    // LineageOS's MuteButtonController (a SimpleCheckableButtonController): one label and one icon in both states, the
    // checked and unchecked words only in the content description (CheckableButtonController's setButton and
    // onCheckedChanged); its doCheckedChanged is delegate.muteClicked(isChecked).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/ButtonController.java#MuteButtonController
    // not ported: isEnabled, setEnabled, isAllowed, setAllowed, setChecked, getInCallButtonId, setButton, resetButton (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#updateButtonStates)
    // not ported: setShouldShowMoreIndicator (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CheckableLabeledButton)
    val isChecked = state.muted
    val checkedDescription = "Muted"
    val uncheckedDescription = "Unmuted"
    buttons[InCallButtonIds.BUTTON_MUTE] = CallButton(
        icon = AppIcons.MicOff,
        label = "Mute",
        on = isChecked,
        enabled = call.canMute,
        description = if (isChecked) checkedDescription else uncheckedDescription
    ) { actions.mute(!isChecked) }
    // Tones mean nothing on an encrypted line: no keypad there.
    buttons[InCallButtonIds.BUTTON_DIALPAD] = CallButton(AppIcons.Dialpad, "Keypad", on = false, enabled = !call.encrypted && !call.video, onClick = onKeypad)
    // SpeakerButtonController's setAudioState and setButton: the info's label and icon (the device's name for its label
    // when known), the content description with ", is on" or ", is Off" (isOffContentDescription only in
    // nonBluetoothMode and unchecked); a click is onCheckedChanged's toggleSpeakerphone in nonBluetoothMode, else
    // onClick's showAudioRouteSelector. Held, the routes in every mode (the app's long press).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/ButtonController.java#SpeakerButtonController
    // not ported: isEnabled, setEnabled, isAllowed, setAllowed, setChecked, getInCallButtonId (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#updateButtonStates)
    // not ported: setShouldShowMoreIndicator (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CheckableLabeledButton)
    val info = SpeakerButtonInfo(state)
    val nonBluetoothMode = info.nonBluetoothMode
    val contentDescription = info.contentDescription
    val isOnContentDescription = contentDescription + ", is on"
    val isOffContentDescription = contentDescription + ", is Off"
    buttons[InCallButtonIds.BUTTON_AUDIO] = CallButton(
        icon = info.icon,
        label = info.deviceName?.takeIf { it.isNotEmpty() } ?: info.label,
        on = info.isChecked,
        enabled = true,
        description = if (nonBluetoothMode && !info.isChecked) isOffContentDescription else isOnContentDescription,
        motion = if (route?.kind == AudioRoute.Kind.SPEAKER) ControlMotion.WAVES else ControlMotion.NONE,
        onLongPress = { routes = true },
        extra = {
            RouteMenu(expanded = routes, state = state, onPick = {
                actions.route(it)
                routes = false
            }, onDismissRequest = { routes = false })
        }
    ) {
        if (nonBluetoothMode) {
            // CallButtonPresenter#toggleSpeakerphone: ROUTE_SPEAKER, or ROUTE_WIRED_OR_EARPIECE when on the speaker.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallButtonPresenter.java#toggleSpeakerphone
            // not ported: inCallButtonUi.setAudioState, LogUtil (platform: the app logs nothing of a call)
            val newRoute = if (route?.kind == AudioRoute.Kind.SPEAKER) {
                state.routes.firstOrNull { it.kind == AudioRoute.Kind.WIRED } ?: state.routes.firstOrNull { it.kind == AudioRoute.Kind.EARPIECE }
            } else {
                state.routes.firstOrNull { it.kind == AudioRoute.Kind.SPEAKER }
            }
            newRoute?.let(actions::route)
        } else {
            // delegate.showAudioRouteSelector()
            routes = true
        }
    }
    if (!call.video) {
        // CallButtonPresenter's updateButtonsState: show either HOLD or SWAP, but not both: SWAP for a line that swaps
        // its conference itself (canSwap with no second call behind), HOLD only when the call can hold.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallButtonPresenter.java#updateButtonsState
        val showSwap = call.canSwap && state.secondary == null
        val showHold = !showSwap && call.canHold
        val showAddCall = state.secondary == null && !call.encrypted
        val showMerge = call.canMerge
        // A second call: the dialpad opens, Telecom holds this one when the new one goes out, and Merge joins them after.
        buttons[InCallButtonIds.BUTTON_ADD_CALL] = CallButton(
            AppIcons.AddCall,
            "Add call",
            on = false,
            enabled = showAddCall,
            motion = ControlMotion.TURN,
            onClick = onAddCall
        )
        if (showHold) {
            // HoldButtonController: incall_label_hold and quantum_ic_pause in both states, checkedContentDescription
            // incall_content_description_unhold, uncheckedContentDescription incall_content_description_hold; its
            // doCheckedChanged is delegate.holdClicked(isChecked).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/ButtonController.java#HoldButtonController
            buttons[InCallButtonIds.BUTTON_HOLD] = CallButton(
                icon = AppIcons.Hold,
                label = "Hold",
                on = held,
                enabled = true,
                description = if (held) "Resume call" else "Hold call"
            ) { actions.hold(call.id, !held) }
        }
        if (showSwap) {
            buttons[InCallButtonIds.BUTTON_SWAP] = CallButton(AppIcons.Swap, "Swap", on = false, enabled = true, motion = ControlMotion.TURN) {
                actions.swap(call.id)
            }
        }
        state.secondary?.let { other ->
            // The call behind: SWITCH_TO_SECONDARY, "Swap" as its SwitchToSecondaryController names it.
            buttons[InCallButtonIds.BUTTON_SWITCH_TO_SECONDARY] = CallButton(
                AppIcons.Swap,
                "Swap",
                on = false,
                enabled = call.phase != CallPhase.RINGING && other.phase != CallPhase.RINGING,
                motion = ControlMotion.TURN
            ) { actions.swap(call.id) }
        }
        if (showMerge) {
            buttons[InCallButtonIds.BUTTON_MERGE] = CallButton(AppIcons.Merge, "Merge", on = false, enabled = call.phase != CallPhase.RINGING) {
                actions.merge(call.id)
            }
        }
    }
    // A video call's camera, which LineageOS's mapping does not hold (its video screen has its own buttons): after the others.
    val videoButtons = if (call.video) {
        listOf(
            CallButton(
                icon = if (camera.on) AppIcons.Videocam else AppIcons.VideocamOff,
                label = if (camera.on) "Camera off" else "Camera on",
                on = !camera.on,
                enabled = true
            ) { actions.camera(call.id, camera.copy(on = !camera.on)) },
            CallButton(AppIcons.CameraSwitch, "Switch camera", on = false, enabled = camera.on) {
                actions.camera(call.id, camera.copy(front = !camera.front))
            }
        )
    } else emptyList()

    // The cells: updateButtonStates over the grid's six; what the chooser leaves out takes More, in the last cell, only
    // when one of them can be used.
    val numVisibleButtons = INCALL_NUM_ROWS * BUTTONS_PER_ROW
    val everyButton = (updateButtonStates(buttons, chooser, buttons.size) + buttons.keys).distinct()
    var buttonsToPlace = updateButtonStates(buttons, chooser, numVisibleButtons)
    val needsMore = ((everyButton - buttonsToPlace.toSet()).mapNotNull { buttons[it] } + videoButtons).any { it.enabled }
    if (needsMore) buttonsToPlace = updateButtonStates(buttons, chooser, numVisibleButtons - 1)
    val chosenRest = (everyButton - buttonsToPlace.toSet()).mapNotNull { buttons[it] }
    val moreButton = CallButton(
        icon = AppIcons.MoreVert,
        label = "More",
        on = false,
        enabled = true,
        // Two groups in the callers' order: what ButtonChooser left, then a video call's camera.
        extra = { MoreMenu(expanded = more, groups = listOf(chosenRest, videoButtons), onDismissRequest = { more = false }) }
    ) { more = true }
    val buttonsPlaced = buttonsToPlace.mapNotNull { buttons[it] } + if (needsMore) listOf(moreButton) else emptyList()
    // Each placed button's InCallButtonIds, More after the last id (BUTTON_COUNT): the grid keys its cells by them.
    val buttonIds = buttonsToPlace.filter { it in buttons } + if (needsMore) listOf(InCallButtonIds.BUTTON_COUNT) else emptyList()
    IncallButtonGrid(buttonsPlaced, buttonIds)
}

/**
 * Which buttons take the grid's cells, as InCallButtonGridFragment's updateButtonStates asks the chooser: the allowed
 * buttons and the disabled ones among them, the placement for [numVisibleButtons] cells, in the chooser's order.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/InCallButtonGridFragment.java#updateButtonStates
 * not ported: setButton (each CallButton carries its own state and action)
 * not ported: ButtonChooserFactory.newButtonChooser when no chooser is given (CallControls always gives the call's)
 * not ported: incall_num_rows (the caller's numVisibleButtons)
 * not ported: setVisibility (IncallButtonGrid keeps an empty cell's place, INVISIBLE)
 * not ported: newInstance (the fragment's factory: the grid is composed)
 * not ported: onCreate (the fragment's listener: the grid is composed)
 * not ported: onCreateView (the layout: IncallButtonGrid)
 * not ported: onViewCreated (the fragment's listener: the grid is composed)
 * not ported: onDestroyView (the fragment's listener: the grid is composed)
 * not ported: onInCallScreenDialpadVisibilityChange (the keypad replaces the grid, which leaves the accessibility tree)
 */
private fun updateButtonStates(buttonControllers: Map<Int, CallButton>, buttonChooser: ButtonChooser, numVisibleButtons: Int): List<Int> {
    val allowedButtons = LinkedHashSet<Int>()
    val disabledButtons = LinkedHashSet<Int>()
    for ((button, controller) in buttonControllers) {
        allowedButtons.add(button)
        if (!controller.enabled) {
            disabledButtons.add(button)
        }
    }
    return buttonChooser.getButtonPlacement(numVisibleButtons, allowedButtons, disabledButtons)
}

/**
 * incall_button_grid.xml: inside the window's horizontal margins (layout_marginStart and layout_marginEnd
 * incall_window_margin_horizontal), a GridLayout of columnCount 3, horizontal, each CheckableLabeledButton of
 * layout_width 0dp and layout_columnWeight 1, its gravity centre; the second row's buttons layout_marginTop
 * incall_button_vertical_padding. Its sizes from values-w260dp-h580dp on a window at least 260 dp wide and 580 dp
 * high, from values otherwise (incall_labeled_button_size, tools_button_height as the cell's least height, the row's
 * padding); a resource qualifier reads the configuration's screen sizes, so they are read here. A cell with no button
 * keeps its place, as INVISIBLE.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/layout/incall_button_grid.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/values-w260dp-h580dp/dimens.xml
 * Drawn in Compose as the former row of pills was, and the pane its menus open above as the call's sheet provided it
 * (menuPane, LocalMenuPane), so a menu never covers a button:
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControls
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen
 * not ported: CallControls (the former row's own function: rewritten above as the model's grid, only its Compose layout comes here)
 * not ported: CallScreen (the screen: only its sheet's menuPane and LocalMenuPane come here)
 * not ported: android:enabled (each CallButton says whether it is enabled), tools:background (design time only)
 * not ported: incall_labelText (each CallButton has its own label)
 * not ported: BalancedFlow (the row of pills: the grid's cells are of equal weight)
 */
@Composable
private fun IncallButtonGrid(buttons: List<CallButton>, buttonIds: List<Int>) {
    val configuration = LocalConfiguration.current
    val large = configuration.screenWidthDp >= 260 && configuration.screenHeightDp >= 580
    val incallLabeledButtonSize = incallLabeledButtonSize()
    val toolsButtonHeight = if (large) 92.dp else 76.dp
    val incallButtonVerticalPadding = if (large) 16.dp else 8.dp
    // The menus open above the call's sheet, the pane CallScreen provides (LocalMenuPane), as before.
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = IncallWindowMarginHorizontal, end = IncallWindowMarginHorizontal),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Each row as FlorisBoard's ImeUi row: the one-handed side read from the settings, the cells laid from the
        // start for END (a right hand, More last at the bottom end) and from the end for START (Settings' Left-handed,
        // More at the bottom start), each cell keeping its own layout.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
        // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (the cells keep their weight), the
        // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        for (row in 0 until INCALL_NUM_ROWS) {
            Row(Modifier.fillMaxWidth().padding(top = if (row > 0) incallButtonVerticalPadding else 0.dp)) {
                val columns = if (oneHandedMode == OneHandedMode.START) (BUTTONS_PER_ROW - 1 downTo 0) else (0 until BUTTONS_PER_ROW)
                for (column in columns) {
                    val order = row * BUTTONS_PER_ROW + column
                    Box(Modifier.weight(1f).heightIn(min = toolsButtonHeight), contentAlignment = Alignment.TopCenter) {
                        // Keyed by the button's id, as each model CheckableLabeledButton keeps its own iconResource:
                        // a cell given another button makes it anew, never with the old one's state.
                        buttons.getOrNull(order)?.let { button ->
                            key(buttonIds[order]) { CheckableLabeledButton(button, incallLabeledButtonSize, order) }
                        }
                    }
                }
            }
        }
    }
}

/** incall_window_margin_horizontal (values/dimens.xml). */
internal val IncallWindowMarginHorizontal = 24.dp

/**
 * incall_labeled_button_size, the round icon view of a labeled button: 48 dp in values, 64 dp in values-w260dp-h580dp,
 * read as the grid read it (a window at least 260 dp wide and 580 dp high). The grid's buttons and the ringing call's
 * row read it here, so both stay one size.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/values/dimens.xml#incall_labeled_button_size
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#IncallButtonGrid
 * not ported: incall_button_label_margin, incall_button_padding, incall_button_vertical_padding, tools_button_height, incall_window_margin_horizontal (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#IncallButtonGrid)
 * not ported: incall_button_elevation (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CheckableLabeledButton)
 * not ported: incall_avatar_size, incall_dialpad_allowed, incall_num_rows, paginator_dot_radius, paginator_dots_separation, paginator_height, paginator_width (platform: no paginator or avatar resource here)
 * not ported: IncallButtonGrid's rows, cells and toolsButtonHeight (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#IncallButtonGrid)
 */
@Composable
internal fun incallLabeledButtonSize(): Dp {
    val configuration = LocalConfiguration.current
    val large = configuration.screenWidthDp >= 260 && configuration.screenHeightDp >= 580
    val incallLabeledButtonSize = if (large) 64.dp else 48.dp
    return incallLabeledButtonSize
}

/** incall_labeled_button_icon_size (values/dimens.xml), the image inside the round icon view, in both windows. */
internal val IncallLabeledButtonIconSize = 36.dp

/** InCallButtonGridFragment's BUTTONS_PER_ROW and the grid's incall_num_rows. */
private const val BUTTONS_PER_ROW = 3
private const val INCALL_NUM_ROWS = 2

/**
 * One button of the grid, LineageOS's CheckableLabeledButton (Apache-2.0, The Android Open Source Project): a vertical
 * LinearLayout centred horizontally, incall_button_padding around it, the round icon view incall_labeled_button_size
 * wide with its image incall_labeled_button_icon_size inside, the label incall_button_label_margin under it on a
 * single line, centred. Its round icon view is Material 3 Expressive's filled tonal icon toggle button (the toggle's
 * three shapes, the theme's tonal toggle roles), its checked state the CallButton's; a long press where the button
 * has one (the speaker's routes). Turned on, light spreads from the centre in the checked container colour. Its motion
 * is DialerTheme's expressive scheme: the press a fast spatial spring, the light, the turn and the icon's growth the
 * default spatial one, the fades the effects ones.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#CheckableLabeledButton
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 * not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt; its specs read through MaterialTheme.motionScheme)
 * not ported: refreshDrawableState's DISABLED_STATE_OPACITY (Material's disabled roles and the label's 38 % instead)
 * not ported: setCheckedColor, getIconDrawable, setLabelText (a CallButton gives icon, label, colours)
 * not ported: setShouldShowMoreIndicator, backgroundMore (More opens its own menu, no arrow drawn)
 * not ported: isChecked, setChecked, toggle, performSetChecked, userRequestedSetChecked, broadcasting (the checked
 * state is the call's, from CallsState; the tap hands the request to the CallButton)
 * not ported: onCreateDrawableState, drawableStateChanged, CHECKED_STATE_SET (Compose redraws from the state)
 * not ported: setOnCheckedChangeListener, OnCheckedChangeListener, performClick, isCheckable (IconToggleButton's onCheckedChange)
 * not ported: onRestoreInstanceState, onSaveInstanceState, SavedState (the state lives in CallStore)
 * not ported: createFromParcel, newArray, describeContents, writeToParcel (SavedState's Parcelable: no saved state)
 * not ported: setElevation, incall_button_elevation (0 dp), setStateListAnimator (the press is the expressive spring)
 * CheckableLabeledButton#init: the whole view, icon and label, is focusable and clickable (setFocusable, setClickable),
 * its icon view and label following its state (setDuplicateParentStateEnabled), so the cell is one click target and one
 * node for TalkBack, described as its controller says (setContentDescription: the checked or unchecked words); the
 * press is drawn on the round icon view. The label one line (setSingleLine) in one weight whatever the state, the
 * shrinking of the app's single labels before its ellipsis (setEllipsize END), so the cells keep one height.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#init
 * https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#AutoSizeStepBased
 * not ported: obtainStyledAttributes, incall_icon, incall_labelText, android_enabled (a CallButton gives icon, label, enabled)
 * not ported: Widget_Material_Button_Colored, incall_button_icon, setImageTintMode, setImageTintList, incall_button_background (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#tonalGlassBody)
 * not ported: setMaxEms (platform: Compose has no ems)
 * not ported: setOutlineProvider (platform: no elevation outline drawn)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CheckableLabeledButton(button: CallButton, iconSize: Dp, order: Int) {
    val haptics = rememberHaptics()
    val accent = MaterialTheme.colorScheme.primary
    val motionScheme = MaterialTheme.motionScheme
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed) 0.92f else 1f, motionScheme.fastSpatialSpec(), label = "sink")
    val fill by animateFloatAsState(if (button.on) 1f else 0f, motionScheme.defaultSpatialSpec(), label = "fill")
    // The model's iconView is never left turned (setIconDrawable only swaps the drawing it holds): the tap's motion is a
    // whole turn, so the icon always comes to rest upright; the turn belongs to the button (IncallButtonGrid keys each
    // cell by the button's id), never handed to the next button of its cell.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#setIconDrawable
    // not ported: setImageResource, iconResource (platform: Compose draws the ImageVector it is given)
    val turn = remember { Animatable(0f) }
    var turns by remember { mutableStateOf(0) }
    val turnSpec = motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(turns) { if (turns > 0) turn.animateTo(turns * 360f, turnSpec) }
    val alpha = if (button.enabled) 1f else 0.38f
    val shapes = remember {
        IconToggleButtonShapes(
            shape = MediumIconButtonTokens.ContainerShapeRound,
            pressedShape = MediumIconButtonTokens.PressedContainerShape,
            checkedShape = MediumIconButtonTokens.SelectedContainerShapeRound
        )
    }
    // Material 3 Expressive's filled tonal icon toggle button's roles, from the theme in place (its Theme setting, a
    // poster's dark scheme), never the system's mode nor a colour of ours: unchecked its container (secondaryContainer)
    // under its content, checked its checked container under its checked content.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#FilledTonalIconToggleButton
    val colors = IconButtonDefaults.filledTonalIconToggleButtonColors()
    val wash = colors.containerColor(button.enabled, checked = true)
    // incall_labeled_button_icon_size, the image inside the round icon view.
    val imageSize = IncallLabeledButtonIconSize
    // The container's shape at this moment, its morph included, as IconToggleButton resolves it (shapeForInteraction):
    // the same Shape draws the container, the checked wash and the waves (requests.md point 88).
    val shape = shapeForInteraction(button.on, shapes, press)

    Appear(order) {
        // init: setFocusable(true), setClickable(true), setEnabled(enabled) on the whole LinearLayout (layout_width 0dp
        // with layout_columnWeight 1: the cell's width), setContentDescription from its controller; then
        // setPadding(paddingSize) inside it, incall_button_padding on each side.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    enabled = button.enabled,
                    role = Role.Button,
                    onClickLabel = button.label,
                    onLongClick = button.onLongPress?.let { long ->
                        {
                            haptics.firm()
                            long()
                        }
                    },
                    onClick = {
                        if (button.motion == ControlMotion.TURN) {
                            haptics.tick()
                            turns++
                        } else {
                            haptics.toggle(!button.on)
                        }
                        button.onClick()
                    }
                )
                .semantics { contentDescription = button.description }
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .testTag("iconView")
                    .graphicsLayer {
                        scaleX = sink
                        scaleY = sink
                    }
                    .then(if (button.motion == ControlMotion.WAVES && button.on) Modifier.soundWaves(accent, shape) else Modifier)
            ) {
                // iconView: setDuplicateParentStateEnabled(true), its press and checked state the button's.
                IconToggleButtonImpl(
                    shape = shape,
                    colors = colors,
                    modifier = Modifier.size(iconSize),
                    enabled = button.enabled
                ) {
                    // The checked wash: the container's own outline growing from its centre (Outline.kt's drawOutline).
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-graphics/src/commonMain/kotlin/androidx/compose/ui/graphics/Outline.kt#drawOutline
                    Canvas(Modifier.fillMaxSize()) {
                        if (fill > 0.01f) {
                            val outline = shape.createOutline(size, layoutDirection, this)
                            scale(fill.coerceAtMost(1.05f)) {
                                drawOutline(outline, wash, alpha = fill.coerceIn(0f, 1f))
                            }
                        }
                    }
                    // A small part: the icon's room follows on the fast spatial spring, as its scale (SizeTransform keeps
                    // its clip, only its spec read from the scheme).
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
                    // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
                    AnimatedContent(
                        targetState = button.icon,
                        transitionSpec = {
                            (scaleIn(motionScheme.fastSpatialSpec(), initialScale = 0.4f) + fadeIn(motionScheme.defaultEffectsSpec())) togetherWith
                                (scaleOut(motionScheme.fastSpatialSpec(), targetScale = 0.4f) + fadeOut(motionScheme.fastEffectsSpec())) using
                                SizeTransform { _, _ -> motionScheme.fastSpatialSpec() }
                        },
                        label = "icon"
                    ) { shown ->
                        // The image says nothing of its own: the button's content description speaks for the cell.
                        Icon(
                            shown,
                            contentDescription = null,
                            tint = lerpColor(colors.contentColor(button.enabled, checked = false), colors.contentColor(button.enabled, checked = true), fill),
                            modifier = Modifier.size(imageSize).testTag("iconDrawable").graphicsLayer { rotationZ = turn.value }
                        )
                    }
                }
                button.extra()
            }
            // incall_button_label_margin.
            Spacer(Modifier.height(8.dp))
            // A small part: the label's room follows on the fast spatial spring (SizeTransform keeps its clip, only its
            // spec read from the scheme).
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
            // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
            AnimatedContent(
                targetState = button.label,
                transitionSpec = {
                    fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()) using
                        SizeTransform { _, _ -> motionScheme.fastSpatialSpec() }
                },
                contentAlignment = Alignment.TopCenter,
                label = "label"
            ) { text ->
                // labelView: Dialer.Incall.TextAppearance.Label in both states (setDuplicateParentStateEnabled changes no
                // weight), setSingleLine, setGravity(CENTER), setEllipsize(END); before the ellipsis it shrinks as the
                // app's single line labels do (ZoneDialog's field label), never under the suite's 14 sp floor.
                val labelStyle = MaterialTheme.typography.labelMedium
                val labelSize = if (labelStyle.fontSize > ReadableMinSize) labelStyle.fontSize else ReadableMinSize
                BasicText(
                    text,
                    style = labelStyle.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha), textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = labelSize, stepSize = 0.5.sp)
                )
            }
        }
    }
}

/**
 * Represents the container color for this icon button, depending on [enabled] and [checked] (IconToggleButtonColors'
 * own is internal to material3; read here as a plain value, the button's fill animates its own wash).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#L1426-L1452
 */
@Stable
internal fun IconToggleButtonColors.containerColor(enabled: Boolean, checked: Boolean): Color {
    return when {
        !enabled -> disabledContainerColor
        !checked -> containerColor
        else -> checkedContainerColor
    }
}

/** Represents the content color for this icon button, depending on [enabled] and [checked]. */
@Stable
internal fun IconToggleButtonColors.contentColor(enabled: Boolean, checked: Boolean): Color {
    return when {
        !enabled -> disabledContentColor
        !checked -> contentColor
        else -> checkedContentColor
    }
}

/**
 * The tonal container under the kit's glass: the role's own colour at BoldIconButton's tonal alphas, so the glass
 * keeps the theme's secondaryContainer inside the round shape instead of the zone's neutral grey.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#FilledTonalIconToggleButton
 * not ported: FilledTonalIconToggleButton's Surface (the glass body or the role's background draws the container)
 */
@Composable
internal fun tonalGlassBody(shape: Shape, colors: IconToggleButtonColors, enabled: Boolean): Modifier {
    val glass = LocalGlass.current
    val containerColor = colors.containerColor(enabled, checked = false)
    val tinted = rememberTinted(glass, containerColor.copy(alpha = if (glass?.dark == true) 0.30f else 0.42f))
    return if (tinted != null) Modifier.glassZone(shape, tinted, lens = 1.3f) else Modifier.background(containerColor, shape)
}

/**
 * Material 3 Expressive's medium icon button, wide: the tokens of the pills and of the pill Hang up is drawn in (the
 * container ContainerShapeRound is CornerFull, the pressed one PressedContainerShape CornerMedium, the selected one
 * SelectedContainerShapeRound CornerLarge).
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/MediumIconButtonTokens.kt#MediumIconButtonTokens
 * (ContainerShapeSquare, SelectedContainerShapeSquare, the default and narrow spaces and the outline width are not
 * ported: the pills are wide and round, never square, narrow or outlined.)
 * not ported: ContainerHeight, IconSize, WideLeadingSpace, WideTrailingSpace (the grid's buttons take the tonal toggle
 * button's own sizes; only the shapes are read here)
 */
private object MediumIconButtonTokens {
    val ContainerShapeRound: CornerBasedShape = CircleShape
    val PressedContainerShape: CornerBasedShape = ShapeDefaults.Medium
    val SelectedContainerShapeRound: CornerBasedShape = ShapeDefaults.Large
}

/**
 * The shapes of a toggle button: it morphs between these three depending on the interaction, assuming all of them
 * are corner based shapes.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#IconToggleButtonShapes
 *
 * @property shape is the unchecked shape.
 * @property pressedShape is the pressed shape.
 * @property checkedShape is the checked shape.
 */
private class IconToggleButtonShapes(
    val shape: Shape,
    val pressedShape: Shape = shape,
    val checkedShape: Shape = shape
) {
    /** Returns a copy of these shapes, optionally overriding some of the values. */
    fun copy(
        shape: Shape? = this.shape,
        pressedShape: Shape? = this.pressedShape,
        checkedShape: Shape? = this.checkedShape
    ): IconToggleButtonShapes =
        IconToggleButtonShapes(
            shape = shape.takeOrElse { this.shape },
            pressedShape = pressedShape.takeOrElse { this.pressedShape },
            checkedShape = checkedShape.takeOrElse { this.checkedShape }
        )

    fun Shape?.takeOrElse(block: () -> Shape): Shape = this ?: block()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || other !is IconToggleButtonShapes) return false

        if (shape != other.shape) return false
        if (pressedShape != other.pressedShape) return false
        if (checkedShape != other.checkedShape) return false

        return true
    }

    override fun hashCode(): Int {
        var result = shape.hashCode()
        result = 31 * result + pressedShape.hashCode()
        result = 31 * result + checkedShape.hashCode()

        return result
    }
}

private val IconToggleButtonShapes.isCornerBasedShape: Boolean
    get() =
        shape is CornerBasedShape &&
            pressedShape is CornerBasedShape &&
            checkedShape is CornerBasedShape

private val IconToggleButtonShapes.isStatic: Boolean
    get() = shape === pressedShape && shape === checkedShape

/**
 * A toggle button in our glass: Material's IconToggleButton with [shapes] and [colors], its container the filled
 * tonal role inside the kit's glass (or the role's own colour without glass) instead of a flat surface and a ripple,
 * plus a long press.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#IconToggleButton
 * (not ported: the overloads without [shapes]; the minimum 48 dp touch target, the buttons are 48 or 64 dp.)
 * not ported: IconToggleButton's own body, shapeForInteraction called inside it (requests.md point 88: its caller
 * resolves the shape once, so the waves and the wash draw the container's own outline), the Impl called directly
 * not ported: toggleable, onCheckedChange, interactionSource (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CheckableLabeledButton:
 * the round icon view follows its parent's state, setDuplicateParentStateEnabled, the whole button takes the click)
 *
 * @param enabled controls the enabled state of this icon button
 * @param shape the shape the container is drawn with at this moment (shapeForInteraction)
 * @param content the content of this icon button, typically an Icon
 */
@Composable
private fun IconToggleButtonImpl(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconToggleButtonColors,
    shape: Shape,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.clip(shape).then(tonalGlassBody(shape, colors, enabled)),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun shapeForInteraction(
    checked: Boolean,
    shapes: IconToggleButtonShapes,
    interactionSource: MutableInteractionSource
): Shape {
    if (shapes.isStatic) {
        return shapes.shape
    }
    // The theme's default effects spec, as IconButton.kt reads MotionSchemeKeyTokens.DefaultEffects: no bounce in this
    // component.
    val defaultAnimationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val pressed by interactionSource.collectIsPressedAsState()

    return shapeByInteraction(shapes, pressed, checked, defaultAnimationSpec)
}

@Composable
private fun shapeByInteraction(
    shapes: IconToggleButtonShapes,
    pressed: Boolean,
    checked: Boolean,
    animationSpec: FiniteAnimationSpec<Float>
): Shape {
    val shape =
        if (pressed) {
            shapes.pressedShape
        } else if (checked) {
            shapes.checkedShape
        } else shapes.shape

    if (shapes.isCornerBasedShape) {
        return key(shapes) { rememberAnimatedShape(shape as CornerBasedShape, animationSpec) }
    }
    return shape
}

/**
 * A state class that manages the animation between different corner based shapes: the progress of the morph, the
 * start and the target shapes; it reverses smoothly when the target goes back to the start before the end.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#AnimatedShapeState
 */
@Stable
private class AnimatedShapeState(
    initialShape: CornerBasedShape,
    val spec: FiniteAnimationSpec<Float>
) {
    var startShape: CornerBasedShape = initialShape
    var targetShape: CornerBasedShape = initialShape
    val progress = Animatable(1f)

    private var cachedProgress: Float = -1f
    private var cachedMorphedShape: CornerBasedShape? = null

    /** The shape between start and target at [progress], kept while it does not move. */
    fun getMorphedShape(): CornerBasedShape {
        val currentProgress = progress.value
        val cached = cachedMorphedShape

        if (currentProgress == cachedProgress && cached != null) {
            return cached
        }

        val morphed = lerpShape(startShape, targetShape, currentProgress)
        cachedProgress = currentProgress
        cachedMorphedShape = morphed
        return morphed
    }

    suspend fun animateToShape(newTarget: CornerBasedShape) {
        if (targetShape == newTarget) return

        if (newTarget == startShape) {
            // The user reversed their action before the animation finished: flip the progress, reverse the velocity.
            startShape = targetShape
            targetShape = newTarget
            cachedMorphedShape = null

            val p = progress.value
            val v = progress.velocity

            progress.snapTo(1f - p)
            progress.animateTo(1f, spec, initialVelocity = -v)
        } else {
            // A new target: freeze the shape visible now and morph from it.
            val currentProgress = progress.value
            val capturedStart = startShape
            val capturedTarget = targetShape

            startShape =
                when (currentProgress) {
                    1f -> capturedTarget
                    0f -> capturedStart
                    else -> lerpShape(capturedStart, capturedTarget, currentProgress)
                }

            targetShape = newTarget
            cachedMorphedShape = null
            progress.snapTo(0f)
            progress.animateTo(1f, spec)
        }
    }
}

/** The corners between two shapes (Interpolatable.lerp of a corner based shape), each corner resolved at the shape's size. */
private fun lerpShape(start: CornerBasedShape, stop: CornerBasedShape, fraction: Float): CornerBasedShape =
    RoundedCornerShape(
        topStart = lerpCorner(start.topStart, stop.topStart, fraction),
        topEnd = lerpCorner(start.topEnd, stop.topEnd, fraction),
        bottomEnd = lerpCorner(start.bottomEnd, stop.bottomEnd, fraction),
        bottomStart = lerpCorner(start.bottomStart, stop.bottomStart, fraction)
    )

private fun lerpCorner(start: CornerSize, stop: CornerSize, fraction: Float): CornerSize = object : CornerSize {
    override fun toPx(shapeSize: Size, density: Density): Float =
        androidx.compose.ui.util.lerp(start.toPx(shapeSize, density), stop.toPx(shapeSize, density), fraction)
}

@Composable
private fun rememberAnimatedShape(state: AnimatedShapeState): Shape {
    return remember(state) {
        // (not ported: offset and CenterOpticallyCoefficient, the optical centring of the content, internal to material3)
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                // The cached shape, or a new one when the progress advanced
                val morphedShape = state.getMorphedShape()

                // The morphed shape draws the outline
                return morphedShape.createOutline(size, layoutDirection, density)
            }
        }
    }
}

/**
 * Resolves and remembers a shape that smoothly morphs between corner based shapes.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#rememberAnimatedShape
 */
@Composable
private fun rememberAnimatedShape(
    currentShape: CornerBasedShape,
    animationSpec: FiniteAnimationSpec<Float>
): Shape {
    val state =
        remember(animationSpec) {
            AnimatedShapeState(initialShape = currentShape, spec = animationSpec)
        }

    LaunchedEffect(currentShape, state) { state.animateToShape(currentShape) }

    return rememberAnimatedShape(state)
}

/**
 * Hang up apart under the pills: the visual's wide red pill (200 x 72 dp, the icon 32 dp, the visual validated
 * 2026-11-06), round at rest (CornerFull) and the medium corner pressed (MediumIconButtonTokens), in GlassCallButton's
 * red glass (its tint and onCenter, so the wave of glass starts at its centre). No halo nor shadow of its own: the
 * glass lives inside its shape. A sibling of GlassCallButton, which is kept for the incoming call's buttons (not ported:
 * GlassCallButton, it stays in IncomingChoice):
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/IncomingChoice.kt#GlassCallButton
 * Its press is the expressive scheme's fast spatial spring, the corner's change its default effects spec, as
 * IconButton.kt morphs its shapes.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@Composable
internal fun EndCallButton(
    onCenter: ((Offset) -> Unit)? = null,
    onClick: () -> Unit
) {
    // Hang up red as the theme's custom colour: filled, its accent under its onAccent.
    val hangUp = customColors().hangUpFill
    val color = hangUp.accent
    val glass = LocalGlass.current
    val tinted = rememberTinted(glass, color.copy(alpha = 0.66f))
    val motionScheme = MaterialTheme.motionScheme
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed) 0.92f else 1f, motionScheme.fastSpatialSpec(), label = "sink")
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = 200.dp
    val height = 72.dp
    // Round at rest (CornerFull: half the height), the medium corner while pressed, the change sprung.
    val container = with(density) { Size(width.toPx(), height.toPx()) }
    val corner by animateFloatAsState(
        if (pressed) MediumIconButtonTokens.PressedContainerShape.topStart.toPx(container, density) else container.height / 2f,
        motionScheme.defaultEffectsSpec(),
        label = "corner"
    )
    val shape = if (corner >= container.height / 2f - 0.5f) MediumIconButtonTokens.ContainerShapeRound else RoundedCornerShape(with(density) { corner.toDp() })
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width, height)
            .graphicsLayer {
                scaleX = sink
                scaleY = sink
            }
            .then(if (onCenter != null) Modifier.onGloballyPositioned { onCenter(it.boundsInRoot().center) } else Modifier)
    ) {
        val base = Modifier.size(width, height).clip(shape)
        Box(
            contentAlignment = Alignment.Center,
            modifier = (if (tinted != null) base.glassZone(shape, tinted, lens = 1.6f) else base.background(color))
                .clickable(interactionSource = press, indication = null, role = Role.Button, onClickLabel = "Hang up", onClick = onClick)
        ) {
            Icon(AppIcons.CallEnd, contentDescription = "Hang up", tint = hangUp.onAccent, modifier = Modifier.size(32.dp))
        }
    }
}

/**
 * Rises into place, a little after the controls before it: a move and a scale, the expressive scheme's default spatial
 * spring ([modifier] is the place its parent gives it, a tile's in the pills' row). Once per call and panel: the call
 * and the panel CallScreen provides ([LocalAppearPanel]) keep in CallStore that it has played, so the screen made again
 * for the same call (a return from the island, a panel swapped back) shows the buttons in place from the first frame;
 * with none provided it plays at each composition.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#Appear
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@Composable
fun Appear(order: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val panel = LocalAppearPanel.current
    val rise = remember { Animatable(if (panel != null && panel.first.hasShownAppear(panel.second, panel.third)) 1f else 0f) }
    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (rise.value >= 1f) return@LaunchedEffect
        // Played from here on: every button of the panel has read its rest in this same composition.
        panel?.let { it.first.setHasShownAppear(it.second, it.third, true) }
        delay(order * STAGGER_MS)
        rise.animateTo(1f, defaultSpatialSpec)
    }
    Box(
        modifier.graphicsLayer {
            val p = rise.value
            alpha = p.coerceIn(0f, 1f)
            val s = 0.7f + 0.3f * p
            scaleX = s
            scaleY = s
            translationY = (1f - p) * 24.dp.toPx()
        }
    ) { content() }
}

/**
 * One control: a round drop of glass that sinks under the finger. Turned
 * on, the accent fills it from the centre like a drop spreading, and its
 * icon turns into the other one; the speaker, while on, sends out waves.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallControl(
    icon: ImageVector,
    label: String,
    on: Boolean,
    enabled: Boolean = true,
    motion: ControlMotion = ControlMotion.NONE,
    order: Int = 0,
    onLongPress: (() -> Unit)? = null,
    extra: @Composable () -> Unit = {},
    diameter: androidx.compose.ui.unit.Dp = ControlSize,
    imageSize: androidx.compose.ui.unit.Dp = diameter * 0.36f,
    labelShown: Boolean = true,
    contentDescription: String = label,
    onClick: () -> Unit
) {
    // The round drop [diameter] wide, its icon [imageSize] (a little over a third of it unless the caller gives the
    // grid's incall_labeled_button_icon_size); the label 8 dp under it, as CheckableLabeledButton.init's
    // labelParams.topMargin. [contentDescription] the words TalkBack says (setContentDescription), the label by default.
    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#init
    val iconSize = diameter
    val haptics = rememberHaptics()
    val accent = MaterialTheme.colorScheme.primary
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // DialerTheme's expressive scheme, as CallPill: the press fast spatial, the light and the turn default spatial.
    val motionScheme = MaterialTheme.motionScheme
    val sink by animateFloatAsState(if (pressed) 0.88f else 1f, motionScheme.fastSpatialSpec(), label = "sink")
    val fill by animateFloatAsState(if (on) 1f else 0f, motionScheme.defaultSpatialSpec(), label = "fill")
    // A whole turn, ending upright, as CheckableLabeledButton's (the model's iconView never left turned).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#setIconDrawable
    // not ported: setImageResource, iconResource (platform: Compose draws the ImageVector it is given)
    val turn = remember { Animatable(0f) }
    var turns by remember { mutableStateOf(0) }
    val turnSpec = motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(turns) { if (turns > 0) turn.animateTo(turns * 360f, turnSpec) }
    val alpha = if (enabled) 1f else 0.38f

    Appear(order) {
        // At least the drop and a margin wide, never a fixed width around words. CheckableLabeledButton#init: the whole
        // control, drop, gap and label, is the click target (setFocusable, setClickable), the drop following its press
        // (setDuplicateParentStateEnabled); one node for TalkBack, its label its name.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#init
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(min = iconSize + if (labelShown) 16.dp else 0.dp)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = label,
                    onLongClick = onLongPress?.let { long ->
                        {
                            haptics.firm()
                            long()
                        }
                    },
                    onClick = {
                        if (motion == ControlMotion.TURN) {
                            haptics.tick()
                            turns++
                        } else {
                            haptics.toggle(!on)
                        }
                        onClick()
                    }
                )
                .semantics { this.contentDescription = contentDescription }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(iconSize)
                    .testTag("iconView")
                    .graphicsLayer {
                        scaleX = sink
                        scaleY = sink
                    }
                    .then(if (motion == ControlMotion.WAVES && on) Modifier.soundWaves(accent) else Modifier)
            ) {
                // The filled tonal icon toggle button's roles, as CheckableLabeledButton's, in the kit's glass.
                val colors = IconButtonDefaults.filledTonalIconToggleButtonColors()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(iconSize).clip(CircleShape).then(tonalGlassBody(CircleShape, colors, enabled))
                ) {
                    // Light spreading from the centre, under the icon (iOS's chosen control), in the checked roles.
                    val wash = colors.containerColor(enabled, checked = true)
                    Canvas(Modifier.fillMaxSize()) {
                        if (fill > 0.01f) {
                            drawCircle(wash, radius = size.minDimension / 2f * fill.coerceAtMost(1.05f), alpha = fill.coerceIn(0f, 1f))
                        }
                    }
                    // A small part: the icon's room follows on the fast spatial spring, as its scale (SizeTransform keeps
                    // its clip, only its spec read from the scheme).
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
                    // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
                    AnimatedContent(
                        targetState = icon,
                        transitionSpec = {
                            (scaleIn(motionScheme.fastSpatialSpec(), initialScale = 0.4f) + fadeIn(motionScheme.defaultEffectsSpec())) togetherWith
                                (scaleOut(motionScheme.fastSpatialSpec(), targetScale = 0.4f) + fadeOut(motionScheme.fastEffectsSpec())) using
                                SizeTransform { _, _ -> motionScheme.fastSpatialSpec() }
                        },
                        label = "icon"
                    ) { shown ->
                        Icon(
                            shown,
                            contentDescription = null,
                            tint = lerpColor(colors.contentColor(enabled, checked = false), colors.contentColor(enabled, checked = true), fill),
                            modifier = Modifier.size(imageSize).testTag("iconDrawable").graphicsLayer { rotationZ = turn.value }
                        )
                    }
                }
                extra()
            }
            if (labelShown) {
                Spacer(Modifier.height(8.dp))
                // A small part: the label's room follows on the fast spatial spring (SizeTransform keeps its clip, only
                // its spec read from the scheme).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#SizeTransform
                // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt), SizeTransform (Compose's own, called with the scheme's spec)
                AnimatedContent(
                    targetState = label,
                    transitionSpec = {
                        fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec()) using
                            SizeTransform { _, _ -> motionScheme.fastSpatialSpec() }
                    },
                    contentAlignment = Alignment.TopCenter,
                    label = "label"
                ) { text ->
                    // labelView as CheckableLabeledButton's: one weight in both states, setSingleLine, centred, shrinking
                    // as the app's single line labels do before setEllipsize(END), never under the 14 sp floor.
                    val labelStyle = MaterialTheme.typography.labelMedium
                    val labelSize = if (labelStyle.fontSize > ReadableMinSize) labelStyle.fontSize else ReadableMinSize
                    BasicText(
                        text,
                        style = labelStyle.copy(color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha), textAlign = TextAlign.Center),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = labelSize, stepSize = 0.5.sp)
                    )
                }
            }
        }
    }
}

/** Arcs of sound leaving the button on both sides, one after the other, while the speaker is on (and the face while dialing). */
@Composable
internal fun Modifier.soundWaves(color: Color): Modifier {
    // A loop, kept on its own linear clock: the scheme's specs are finite springs, the sound goes on while the speaker is.
    val waves = rememberInfiniteTransition(label = "waves")
    val t by waves.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "t")
    return drawBehind {
        val r = size.minDimension / 2f
        for (k in 0 until 2) {
            val p = (t + k / 2f) % 1f
            val radius = r * (1.05f + 0.45f * p)
            val a = (1f - p) * (1f - p) * 0.6f
            val stroke = Stroke(width = 2.5.dp.toPx() * (1f - 0.5f * p))
            val box = Size(radius * 2, radius * 2)
            val topLeft = Offset(center.x - radius, center.y - radius)
            drawArc(color.copy(alpha = a), -35f, 70f, false, topLeft, box, style = stroke)
            drawArc(color.copy(alpha = a), 145f, 70f, false, topLeft, box, style = stroke)
        }
    }
}

/**
 * The waves of a button of the sheet (requests.md point 88): the button's own outline at this moment ([shape], its
 * morph included) growing out of it, one after the other, drawn on its left and right sides only. The outline made as
 * SparklePressNode makes its own (shape.createOutline at the area's size), drawn by Outline.kt's drawOutline as a stroke.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/SparklePress.kt#SparklePressNode
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-graphics/src/commonMain/kotlin/androidx/compose/ui/graphics/Outline.kt#drawOutline
 * not ported: SparklePressNode's onAttach, its press interactions and its SparkleRipple shader (the waves loop while
 * the speaker is on, no press), drawOutline's Brush overload (one colour)
 */
@Composable
internal fun Modifier.soundWaves(color: Color, shape: Shape): Modifier {
    // A loop, kept on its own linear clock: the scheme's specs are finite springs, the sound goes on while the speaker is.
    val waves = rememberInfiniteTransition(label = "waves")
    val t by waves.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "t")
    return drawBehind {
        val r = size.minDimension / 2f
        for (k in 0 until 2) {
            val p = (t + k / 2f) % 1f
            // As the arcs: from 1.05 to 1.5 times the half side, here added around the outline.
            val grow = r * (0.05f + 0.45f * p)
            val a = (1f - p) * (1f - p) * 0.6f
            val strokeWidth = 2.5.dp.toPx() * (1f - 0.5f * p)
            val stroke = Stroke(width = strokeWidth)
            val outer = grow + strokeWidth
            inset(left = -grow, top = -grow, right = -grow, bottom = -grow) {
                val outline = shape.createOutline(size, layoutDirection, this)
                // The left side: what lies left of the button itself; then the right side.
                clipRect(left = -outer, top = -outer, right = grow, bottom = size.height + outer) {
                    drawOutline(outline, color, alpha = a, style = stroke)
                }
                clipRect(left = size.width - grow, top = -outer, right = size.width + outer, bottom = size.height + outer) {
                    drawOutline(outline, color, alpha = a, style = stroke)
                }
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

fun routeIcon(kind: AudioRoute.Kind?): ImageVector = when (kind) {
    AudioRoute.Kind.BLUETOOTH -> AppIcons.Bluetooth
    AudioRoute.Kind.WIRED -> AppIcons.Headset
    else -> AppIcons.Speaker
}

/**
 * A call's menus open above the pane that holds their button (the call's sheet, a video call's controls), as Material's
 * MenuAnchorPosition.Above places a menu: its first candidate puts the menu's bottom on the anchor's top, and the anchor
 * is the pane, so a menu opened from a button low in the pane covers none of the buttons above it. The kit's GlassMenu
 * takes as its anchor the layout it is composed in (its Popup's parent) and keeps MenuAnchorPosition.Below's order
 * (below first, above when there is no room below): MenuAbove lays that layout over the pane, at the pane's bounds
 * ([LocalMenuPane]), its place read from its coordinates in the placement block as Compose's sample reads them; a pane
 * sits at the bottom of the window, so there is no room below it and the menu goes above, [MenuAboveOffset]'s 8 dp
 * between them. Without a pane, the anchor is the place the menu is composed in.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#MenuAnchorPosition
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/samples/src/main/java/androidx/compose/ui/samples/PlacementScopeCoordinatesSample.kt#PlacementScopeCoordinatesSample
 * not ported: MenuAnchorPosition (the kit's GlassMenu keeps its own candidates: Above's order comes through the anchor), Custom (no custom candidates)
 * not ported: PlacementScopeCoordinatesSample (a sample: its coordinates read in the placement block come over), FirstItemHalf (the sample's own layout)
 */
@Composable
internal fun MenuAbove(content: @Composable () -> Unit) {
    val pane = LocalMenuPane.current
    Box(
        Modifier.layout { measurable, constraints ->
            // The anchor's size: the pane's.
            val parentBounds = pane?.parentBounds
            val placeable = measurable.measure(parentBounds?.let { Constraints.fixed(it.width, it.height) } ?: constraints)
            layout(constraints.minWidth, constraints.minHeight) {
                // The anchor's place: the pane's top left, from where this layout sits in the window.
                val coordinates = coordinates
                if (parentBounds != null && coordinates != null) {
                    val topLeft = coordinates.positionInWindow().round()
                    placeable.place(parentBounds.topLeft - topLeft)
                } else {
                    placeable.place(0, 0)
                }
            }
        }
    ) { content() }
}

/**
 * The pane a call's menus open above, kept as Compose's Popup keeps its parent: the layout's coordinates handed in each
 * time it is placed (updateParentLayoutCoordinates), its bounds in the window read from them (updateParentBounds: its
 * size, its position in the window, rounded), a change of bounds read again by [MenuAbove] (parentBounds a state here,
 * where the Popup calls updatePosition).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/window/AndroidPopup.android.kt#updateParentLayoutCoordinates
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/window/AndroidPopup.android.kt#updateParentBounds
 * not ported: updatePosition (GlassMenu places the menu), positionOnScreen (a pane is never in a nested popup: positionInWindow)
 */
@Stable
internal class MenuPane {
    private var parentLayoutCoordinates: LayoutCoordinates? = null
    var parentBounds: IntRect? by mutableStateOf(null)
        private set

    fun updateParentLayoutCoordinates(parentLayoutCoordinates: LayoutCoordinates) {
        this.parentLayoutCoordinates = parentLayoutCoordinates
        updateParentBounds()
    }

    fun updateParentBounds() {
        val coordinates = parentLayoutCoordinates?.takeIf { it.isAttached } ?: return
        val layoutSize = coordinates.size
        val position = coordinates.positionInWindow()
        val layoutPosition = IntOffset(position.x.fastRoundToInt(), position.y.fastRoundToInt())
        val newParentBounds = IntRect(layoutPosition, layoutSize)
        if (newParentBounds != parentBounds) {
            this.parentBounds = newParentBounds
        }
    }
}

/** The pane the menus composed under it open above; none outside a call's panes. */
internal val LocalMenuPane = staticCompositionLocalOf<MenuPane?> { null }

/** The store, the call and the panel whose buttons' entrance [Appear] plays once; none outside a call's panels. */
internal val LocalAppearPanel = staticCompositionLocalOf<Triple<CallStore, Int, String>?> { null }

/** Marks this layout as [pane], as the Popup's own layout hands in its coordinates each time it is placed. */
internal fun Modifier.menuPane(pane: MenuPane): Modifier =
    onGloballyPositioned { coordinates -> pane.updateParentLayoutCoordinates(coordinates) }

/**
 * DropdownMenu's offset, added to every candidate of the position (Material's DropdownMenuPositionProvider): 8 dp
 * upward keeps the kit's 8 dp gap between a menu opened above and its pane.
 */
internal val MenuAboveOffset = DpOffset(0.dp, (-8).dp)

/**
 * Where the sound goes, as Frontr opens a choice: the kit's GlassMenu anchored on the button that opened it (its own
 * window, the screen dimmed, a tap outside or Back closes it), one DropdownMenuGroup of SelectableDropdownMenuItems, the
 * phone at the ear, the speaker, each Bluetooth device by its name, a wired headset; the one in use selected, with the
 * check. Above the button's pane, 8 dp from it ([MenuAbove]).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GlassMenu.kt#GlassMenu
 * not ported: GlassMenu (the kit's copy in ui/component, called as it is)
 */
@Composable
internal fun RouteMenu(expanded: Boolean, state: CallsState, onPick: (AudioRoute) -> Unit, onDismissRequest: () -> Unit) {
    // The open state given to GlassMenu, whose MutableTransitionState keeps the menu while it leaves (point 120).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopup
    MenuAbove {
        GlassMenu(expanded = expanded, onDismissRequest = onDismissRequest, contentOffset = MenuAboveOffset) {
            DropdownMenuGroup(index = 0, count = 1) {
                state.routes.forEach { option ->
                    SelectableDropdownMenuItem(
                        selected = option == state.route,
                        onClick = { onPick(option) },
                        text = option.label
                    )
                }
            }
        }
    }
}

/**
 * The buttons that did not get a pill, as Frontr's menus: the kit's GlassMenu over More, a DropdownMenuGroup per
 * group given (an empty one left out), in the callers' order; a button that cannot be used now stays, greyed, the one
 * that is on (a call held) in the selected container. No dangerous action among them, so no row in the error colour.
 * Above the controls' pane, 8 dp from it ([MenuAbove]): every pill, its label and Hang up stay in sight.
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GlassMenu.kt#GlassMenu
 * not ported: GlassMenu (the kit's copy in ui/component, called as it is)
 */
@Composable
private fun MoreMenu(expanded: Boolean, groups: List<List<CallButton>>, onDismissRequest: () -> Unit) {
    // The open state given to GlassMenu, whose MutableTransitionState keeps the menu while it leaves (point 120).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopup
    MenuAbove {
        GlassMenu(expanded = expanded, onDismissRequest = onDismissRequest, contentOffset = MenuAboveOffset) {
            val shown = groups.filter { it.isNotEmpty() }
            shown.forEachIndexed { index, group ->
                DropdownMenuGroup(index = index, count = shown.size) {
                    group.forEach { button ->
                        CallMenuItem(button) {
                            button.onClick()
                            onDismissRequest()
                        }
                    }
                }
            }
        }
    }
}

/**
 * One button of the call as a menu row: the kit's DropdownMenuItemContent (its centred row, the selected container)
 * with what Material's DropdownMenuItemContent adds and the kit's DropdownMenuItem leaves out: clickable(enabled), and
 * the colours by enabled, the leading icon onSurfaceVariant, the label onSurface, both onSurface at 38 % when disabled
 * (StandardMenuTokens' ItemLeadingIconColor, ItemLabelTextColor, ItemDisabledLabelTextOpacity); on, both
 * onPrimaryContainer as the kit's selected rows.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuItemContent
 * not ported: DropdownMenuItemContent (its Row is the kit's copy, called as it is; only enabled and the colours by
 * enabled come over), the ripple and the interactionSource (the kit's rows draw none), sizeIn's min and max widths
 * (the menu's width is GlassMenu's), contentPadding (the kit's row keeps its own), ProvideTextStyle labelLarge
 * (bodyLarge, as every row of the kit), the trailing icon (none here)
 */
@Composable
private fun CallMenuItem(button: CallButton, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val enabled = button.enabled
    val selected = button.on && enabled
    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val leadingIconColor = when {
        !enabled -> disabledColor
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val textColor = when {
        !enabled -> disabledColor
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    DropdownMenuItemContent(
        selected = selected,
        interaction = Modifier.clickable(
            enabled = enabled,
            role = Role.Button,
            onClick = {
                haptics.tick()
                onClick()
            }
        )
    ) {
        Icon(button.icon, contentDescription = null, tint = leadingIconColor, modifier = Modifier.size(24.dp))
        Text(
            button.label,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

/**
 * Ids for buttons in the in call UI.
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/protocol/InCallButtonIds.java
 */
private object InCallButtonIds {
    const val BUTTON_AUDIO = 0
    const val BUTTON_MUTE = 1
    const val BUTTON_DIALPAD = 2
    const val BUTTON_HOLD = 3
    const val BUTTON_SWAP = 4
    const val BUTTON_UPGRADE_TO_VIDEO = 5
    const val BUTTON_SWITCH_CAMERA = 6
    const val BUTTON_DOWNGRADE_TO_AUDIO = 7
    const val BUTTON_ADD_CALL = 8
    const val BUTTON_MERGE = 9
    const val BUTTON_PAUSE_VIDEO = 10
    const val BUTTON_MANAGE_VIDEO_CONFERENCE = 11
    const val BUTTON_MANAGE_VOICE_CONFERENCE = 12
    const val BUTTON_SWITCH_TO_SECONDARY = 13
    const val BUTTON_SWAP_SIM = 14
    const val BUTTON_RECORD_CALL = 15
    const val BUTTON_UPGRADE_TO_RTT = 16
    const val BUTTON_COUNT = 17
}

/**
 * Holds information about button mapping.
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/MappedButtonConfig.java#MappingInfo
 */
private class MappingInfo(
    /** The Ui slot into which a given button desires to be placed. */
    val slot: Int,
    /**
     * Used to determine which button is chosen for a slot when multiple buttons desire to be placed in the same
     * slot: a lower slotOrder results in the button being chosen.
     */
    val slotOrder: Int,
    /**
     * Used to determine the order in which buttons that weren't chosen for their desired slot are placed into the
     * Ui: a lower conflictOrder results in the button being chosen.
     */
    val conflictOrder: Int,
    /** A button for which the given button conflicts; if it is chosen, the associated button is never chosen. */
    val mutuallyExclusiveButton: Int
) {
    /** Class used to build instances of [MappingInfo]. */
    class Builder(private var slot: Int) {
        private var slotOrder = Int.MAX_VALUE
        private var conflictOrder = Int.MAX_VALUE
        private var mutuallyExclusiveButton = NO_MUTUALLY_EXCLUSIVE_BUTTON_SET

        fun setSlot(slot: Int) = apply { this.slot = slot }
        fun setSlotOrder(slotOrder: Int) = apply { this.slotOrder = slotOrder }
        fun setConflictOrder(conflictOrder: Int) = apply { this.conflictOrder = conflictOrder }
        fun setMutuallyExclusiveButton(button: Int) = apply { this.mutuallyExclusiveButton = button }
        fun build() = MappingInfo(slot, slotOrder, conflictOrder, mutuallyExclusiveButton)
    }

    companion object {
        const val NO_MUTUALLY_EXCLUSIVE_BUTTON_SET = -1

        fun builder(slot: Int) = Builder(slot)
    }
}

/**
 * Determines logical button slot and ordering based on a provided mapping.
 *
 * The provided mapping is declared with the following pieces of information: key, the button for which the mapping
 * applies; [MappingInfo.slot], the arbitrarily indexed slot into which the button desires to be placed;
 * [MappingInfo.slotOrder], used to choose the correct button when multiple desire to be placed in the same slot; and
 * [MappingInfo.conflictOrder], used to determine the overall order for buttons that weren't chosen for their
 * desired slot.
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/MappedButtonConfig.java#MappedButtonConfig
 * (not ported: the AutoValue builder machinery, MappingInfo is a plain class; InCallButtonIdsExtension.toString in
 * the error message, the id is named instead.)
 */
private class MappedButtonConfig(mapping: Map<Int, MappingInfo>) {
    // Android's ArrayMap iterates its integer keys in ascending order: a sorted map keeps that order.
    private val mapping: java.util.TreeMap<Int, MappingInfo> = java.util.TreeMap(mapping)
    private val orderedMappedSlots: List<Int> = findOrderedMappedSlots()

    private fun findOrderedMappedSlots(): List<Int> {
        val slots = HashSet<Int>()
        for (entry in mapping.entries) {
            slots.add(entry.value.slot)
        }
        val orderedSlots = ArrayList(slots)
        orderedSlots.sort()
        return orderedSlots
    }

    /** Returns the slots for which this class has button mapping. */
    fun getOrderedMappedSlots(): List<Int> {
        if (mapping.isEmpty()) {
            return emptyList()
        }
        return orderedMappedSlots
    }

    /** The buttons configured to be placed in the given ui slot. */
    fun getButtonsForSlot(slot: Int): MutableList<Int> {
        val buttons = ArrayList<Int>()
        for (entry in mapping.entries) {
            if (entry.value.slot == slot) {
                buttons.add(entry.key)
            }
        }
        return buttons
    }

    /** Orders buttons that are configured to be placed in the same slot by the natural ordering of the slotOrder. */
    fun getSlotComparator(): Comparator<Int> {
        return Comparator { lhs, rhs ->
            val lhsInfo = lookupMappingInfo(lhs)
            val rhsInfo = lookupMappingInfo(rhs)
            if (lhsInfo.slot != rhsInfo.slot) {
                throw IllegalArgumentException("lhs and rhs don't go in the same slot")
            }
            lhsInfo.slotOrder - rhsInfo.slotOrder
        }
    }

    /** Orders buttons by their conflict score, the natural ordering of the conflictOrder. */
    fun getConflictComparator(): Comparator<Int> {
        return Comparator { lhs, rhs ->
            val lhsInfo = lookupMappingInfo(lhs)
            val rhsInfo = lookupMappingInfo(rhs)
            lhsInfo.conflictOrder - rhsInfo.conflictOrder
        }
    }

    fun lookupMappingInfo(button: Int): MappingInfo {
        return mapping[button] ?: throw IllegalArgumentException("Unknown InCallButtonId: $button")
    }
}

/**
 * Determines where logical buttons should be placed based on the provided mapping.
 *
 * The button placement returned by a call to [getButtonPlacement] is created as follows: one button is placed at
 * each UI slot, using the provided mapping to resolve conflicts. Any allowed buttons that were not chosen for their
 * desired slot are filled in at the end of the list until it becomes the proper size.
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/ButtonChooser.java#ButtonChooser
 */
private class ButtonChooser(private val config: MappedButtonConfig) {

    /**
     * Returns the buttons that should be shown, ordered appropriately.
     *
     * @param numUiButtons the number of ui buttons available.
     * @param allowedButtons the buttons that can be shown.
     * @param disabledButtons the buttons that can be shown but in disabled state.
     * @return a list whose size is at most [numUiButtons], containing the buttons to show.
     */
    fun getButtonPlacement(
        numUiButtons: Int,
        allowedButtons: Set<Int>,
        disabledButtons: Set<Int>
    ): List<Int> {
        require(numUiButtons >= 0)

        if (numUiButtons == 0 || allowedButtons.isEmpty()) {
            return emptyList()
        }

        val placedButtons = ArrayList<Int>()
        val conflicts = ArrayList<Int>()
        placeButtonsInSlots(numUiButtons, allowedButtons, placedButtons, conflicts)
        placeConflictsInOpenSlots(numUiButtons, allowedButtons, disabledButtons, placedButtons, conflicts)
        return placedButtons.toList()
    }

    private fun placeButtonsInSlots(
        numUiButtons: Int,
        allowedButtons: Set<Int>,
        placedButtons: MutableList<Int>,
        conflicts: MutableList<Int>
    ) {
        val configuredSlots = config.getOrderedMappedSlots()
        var i = 0
        while (i < configuredSlots.size && placedButtons.size < numUiButtons) {
            val slotNumber = configuredSlots[i]
            val potentialButtons = config.getButtonsForSlot(slotNumber)
            potentialButtons.sortWith(config.getSlotComparator())
            for (j in potentialButtons.indices) {
                if (allowedButtons.contains(potentialButtons[j])) {
                    placedButtons.add(potentialButtons[j])
                    conflicts.addAll(potentialButtons.subList(j + 1, potentialButtons.size))
                    break
                }
            }
            ++i
        }
    }

    private fun placeConflictsInOpenSlots(
        numUiButtons: Int,
        allowedButtons: Set<Int>,
        disabledButtons: Set<Int>,
        placedButtons: MutableList<Int>,
        conflicts: MutableList<Int>
    ) {
        conflicts.sortWith(config.getConflictComparator())
        for (conflict in conflicts) {
            if (placedButtons.size >= numUiButtons) {
                return
            }

            // If the conflict button is allowed but disabled, don't place it since it probably will
            // move when it's enabled.
            if (!allowedButtons.contains(conflict) || disabledButtons.contains(conflict)) {
                continue
            }

            if (isMutuallyExclusiveButtonAvailable(
                    config.lookupMappingInfo(conflict).mutuallyExclusiveButton, allowedButtons)
            ) {
                continue
            }
            placedButtons.add(conflict)
        }
    }

    private fun isMutuallyExclusiveButtonAvailable(
        mutuallyExclusiveButton: Int,
        allowedButtons: Set<Int>
    ): Boolean {
        if (mutuallyExclusiveButton == MappingInfo.NO_MUTUALLY_EXCLUSIVE_BUTTON_SET) {
            return false
        }
        if (allowedButtons.contains(mutuallyExclusiveButton)) {
            return true
        }
        return false
    }
}

/**
 * Creates the appropriate [ButtonChooser] based on the given information.
 *
 * @param voiceNetworkType the result of a call to TelephonyManager.getVoiceNetworkType().
 * @param isWiFi true if the call is made over WiFi, false otherwise.
 * @param phoneType the result of a call to TelephonyManager.getPhoneType().
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/ButtonChooserFactory.java#newButtonChooser
 */
private fun newButtonChooser(voiceNetworkType: Int, isWiFi: Boolean, phoneType: Int): ButtonChooser {
    if (voiceNetworkType == TelephonyManager.NETWORK_TYPE_LTE || isWiFi) {
        return newImsAndWiFiButtonChooser()
    }

    if (phoneType == TelephonyManager.PHONE_TYPE_CDMA) {
        return newCdmaButtonChooser()
    }

    if (phoneType == TelephonyManager.PHONE_TYPE_GSM) {
        return newGsmButtonChooser()
    }

    return newImsAndWiFiButtonChooser()
}

private fun newImsAndWiFiButtonChooser(): ButtonChooser {
    val mapping = createCommonMapping()
    mapping[InCallButtonIds.BUTTON_MANAGE_VOICE_CONFERENCE] = MappingInfo.builder(4).setSlotOrder(0).build()
    // RTT call is only supported on IMS and WiFi.
    mapping[InCallButtonIds.BUTTON_UPGRADE_TO_RTT] = MappingInfo.builder(3).setSlotOrder(0).build()
    mapping[InCallButtonIds.BUTTON_UPGRADE_TO_VIDEO] = MappingInfo.builder(4).setSlotOrder(10).build()
    mapping[InCallButtonIds.BUTTON_SWITCH_TO_SECONDARY] = MappingInfo.builder(5).setSlotOrder(0).build()
    mapping[InCallButtonIds.BUTTON_HOLD] = MappingInfo.builder(5).setSlotOrder(10).build()

    return ButtonChooser(MappedButtonConfig(mapping))
}

private fun newCdmaButtonChooser(): ButtonChooser {
    val mapping = createCommonMapping()
    mapping[InCallButtonIds.BUTTON_MANAGE_VOICE_CONFERENCE] = MappingInfo.builder(4).setSlotOrder(0).build()
    mapping[InCallButtonIds.BUTTON_UPGRADE_TO_VIDEO] = MappingInfo.builder(4).setSlotOrder(10).build()
    mapping[InCallButtonIds.BUTTON_SWAP] = MappingInfo.builder(5).setSlotOrder(0).build()
    // For multi-sim devices, the first sim's phoneType is used so hold button might be not
    // available for CDMA + GSM devices calling with GSM sim. Adding hold button as low priority
    // here to let telecom control whether it should be shown.
    mapping[InCallButtonIds.BUTTON_HOLD] = MappingInfo.builder(5).setSlotOrder(5).build()
    mapping[InCallButtonIds.BUTTON_SWITCH_TO_SECONDARY] =
        MappingInfo.builder(5)
            .setSlotOrder(Int.MAX_VALUE)
            .setMutuallyExclusiveButton(InCallButtonIds.BUTTON_SWAP)
            .build()

    return ButtonChooser(MappedButtonConfig(mapping))
}

private fun newGsmButtonChooser(): ButtonChooser {
    val mapping = createCommonMapping()
    mapping[InCallButtonIds.BUTTON_SWITCH_TO_SECONDARY] = MappingInfo.builder(4).setSlotOrder(0).build()
    mapping[InCallButtonIds.BUTTON_UPGRADE_TO_VIDEO] = MappingInfo.builder(4).setSlotOrder(10).build()

    // Unlike the other configurations, MANAGE_VOICE_CONFERENCE shares a spot with HOLD for GSM.
    // On GSM, pressing hold while there's a background call just swaps to the background call. It
    // doesn't make sense to show both SWITCH_TO_SECONDARY and HOLD when they do the same thing, so
    // we show MANAGE_VOICE_CONFERENCE instead. Previously MANAGE_VOICE_CONFERENCE would not show.
    mapping[InCallButtonIds.BUTTON_MANAGE_VOICE_CONFERENCE] = MappingInfo.builder(5).setSlotOrder(0).build()
    mapping[InCallButtonIds.BUTTON_HOLD] = MappingInfo.builder(5).setSlotOrder(5).build()

    return ButtonChooser(MappedButtonConfig(mapping))
}

private fun createCommonMapping(): MutableMap<Int, MappingInfo> {
    val mapping = java.util.TreeMap<Int, MappingInfo>()
    mapping[InCallButtonIds.BUTTON_MUTE] = MappingInfo.builder(0).build()
    mapping[InCallButtonIds.BUTTON_DIALPAD] = MappingInfo.builder(1).build()
    mapping[InCallButtonIds.BUTTON_AUDIO] = MappingInfo.builder(2).build()
    mapping[InCallButtonIds.BUTTON_RECORD_CALL] = MappingInfo.builder(3).build()
    mapping[InCallButtonIds.BUTTON_MERGE] = MappingInfo.builder(4).setSlotOrder(5).build()
    mapping[InCallButtonIds.BUTTON_ADD_CALL] = MappingInfo.builder(4).build()
    mapping[InCallButtonIds.BUTTON_SWAP_SIM] = MappingInfo.builder(5).build()
    return mapping
}

val ControlSize = 72.dp
val ControlGap = 28.dp
private const val STAGGER_MS = 45L
