package com.yaz.dialer.feature.call

import android.telephony.TelephonyManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import com.yaz.dialer.ui.component.BalancedFlow
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.DropdownMenuItemContent
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.SelectableDropdownMenuItem
import com.yaz.dialer.ui.component.TileLabel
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.theme.zone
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
    val motion: ControlMotion = ControlMotion.NONE,
    val onLongPress: (() -> Unit)? = null,
    val extra: @Composable () -> Unit = {},
    val onClick: () -> Unit
)

/**
 * The controls of a call, Google Phone 2025's layout in our glass (the visual validated 2026-11-06): one row of
 * four pills, Keypad, Mute, Speaker and More, then Hang up apart under them as a wide red pill. LineageOS's
 * ButtonChooser, with three slots, picks the three buttons that get a pill; the others (Add call, Hold, the
 * camera of a video call) are listed in More. They rise one after the other when the call screen opens.
 *
 * The row is laid out as LineageOS's incall_button_grid.xml centres its buttons in their cells, here four pills
 * 14 dp apart; the 140 dp of the row above the bottom and the 40 dp under Hang up are the sheet's (CallScreen).
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/res/layout/incall_button_grid.xml#GridLayout
 */
@Composable
fun CallControls(
    state: CallsState,
    call: CallInfo,
    actions: CallStore,
    onKeypad: () -> Unit,
    onAddCall: () -> Unit,
    onHangUp: (Offset) -> Unit
) {
    var routes by rememberSaveable { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(false) }
    // Only the earpiece and the speaker: one tap switches. Anything more,
    // a Bluetooth device or a headset, and the tap offers the choice.
    val choice = state.routes.any { it.kind == AudioRoute.Kind.BLUETOOTH || it.kind == AudioRoute.Kind.WIRED }
    val route = state.route
    val held = call.phase == CallPhase.HOLDING
    val camera by actions.camera.collectAsState()
    var hangUpAt by remember { mutableStateOf(Offset.Zero) }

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
    buttons[InCallButtonIds.BUTTON_MUTE] = CallButton(
        icon = if (state.muted) AppIcons.MicOff else AppIcons.Mic,
        label = if (state.muted) "Unmute" else "Mute",
        on = state.muted,
        enabled = call.canMute
    ) { actions.mute(!state.muted) }
    // Tones mean nothing on an encrypted line: no keypad there.
    buttons[InCallButtonIds.BUTTON_DIALPAD] = CallButton(AppIcons.Dialpad, "Keypad", on = false, enabled = !call.encrypted && !call.video, onClick = onKeypad)
    // Sound: a tap switches between the ear and the speaker; with a headset or Bluetooth device about, or held,
    // it offers them all.
    buttons[InCallButtonIds.BUTTON_AUDIO] = CallButton(
        icon = routeIcon(route?.kind),
        label = when {
            route == null -> "Speaker"
            route.kind == AudioRoute.Kind.EARPIECE -> if (choice) "Audio" else "Speaker"
            else -> route.label
        },
        on = route != null && route.kind != AudioRoute.Kind.EARPIECE,
        enabled = true,
        motion = if (route?.kind == AudioRoute.Kind.SPEAKER) ControlMotion.WAVES else ControlMotion.NONE,
        onLongPress = { routes = true },
        extra = {
            RouteMenu(expanded = routes, state = state, onPick = {
                actions.route(it)
                routes = false
            }, onDismissRequest = { routes = false })
        }
    ) {
        if (choice) {
            routes = true
        } else {
            val target = if (route?.kind == AudioRoute.Kind.SPEAKER) AudioRoute.Kind.EARPIECE else AudioRoute.Kind.SPEAKER
            state.routes.firstOrNull { it.kind == target }?.let(actions::route)
        }
    }
    if (!call.video) {
        // A second call: the dialpad opens, Telecom holds this one when the new one goes out, and Merge joins them after.
        buttons[InCallButtonIds.BUTTON_ADD_CALL] = CallButton(
            AppIcons.AddCall,
            "Add call",
            on = false,
            enabled = state.secondary == null && !call.encrypted,
            motion = ControlMotion.TURN,
            onClick = onAddCall
        )
        buttons[InCallButtonIds.BUTTON_HOLD] = CallButton(
            icon = if (held) AppIcons.Play else AppIcons.Hold,
            label = if (held) "Resume" else "Hold",
            on = held,
            enabled = call.canHold
        ) { actions.hold(call.id, !held) }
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

    // The three slots: ButtonChooser over the allowed buttons, the disabled ones apart (it does not move them in).
    val allowedButtons = buttons.keys
    val disabledButtons = buttons.filterValues { !it.enabled }.keys
    val numUiButtons = 3
    val placed = chooser.getButtonPlacement(numUiButtons, allowedButtons, disabledButtons)
    // The pills in the visual's order, Keypad, Mute, Speaker; the rest, in the chooser's order, goes to More.
    val visualOrder = listOf(InCallButtonIds.BUTTON_DIALPAD, InCallButtonIds.BUTTON_MUTE, InCallButtonIds.BUTTON_AUDIO)
    val pills = placed.sortedBy { id -> visualOrder.indexOf(id).let { if (it < 0) visualOrder.size else it } }
    val all = chooser.getButtonPlacement(allowedButtons.size, allowedButtons, disabledButtons)
    val chosenRest = ((all + allowedButtons).distinct() - pills.toSet()).mapNotNull { buttons[it] }
    val rest = chosenRest + videoButtons
    val moreButton = CallButton(
        icon = AppIcons.MoreVert,
        label = "More",
        on = false,
        enabled = true,
        // Two groups in the callers' order: what ButtonChooser left, then a video call's camera.
        extra = { MoreMenu(expanded = more, groups = listOf(chosenRest, videoButtons), onDismissRequest = { more = false }) }
    ) { more = true }
    val slots = pills.mapNotNull { buttons[it] } + if (rest.isNotEmpty()) listOf(moreButton) else emptyList()

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Wide medium icon buttons: leading space, icon, trailing space (MediumIconButtonTokens), 14 dp apart; on a
        // window too narrow for them the pills narrow together.
        val gap = 14.dp
        val wide = MediumIconButtonTokens.WideLeadingSpace + MediumIconButtonTokens.IconSize + MediumIconButtonTokens.WideTrailingSpace
        val width = minOf(wide, (maxWidth - gap * (slots.size - 1)) / slots.size)
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            // The labels at 14 sp, never smaller: a pill is never narrower than [width] and grows to its widest word, the
            // labels wrapping between words; four that no longer fit one line (a large font) go two by two. The kit's
            // BalancedFlow (ui/component/BalancedFlow.kt) measures them in the bold of a pill that is on, the widest.
            BalancedFlow(
                labels = slots.map { it.label },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                floor = width,
                gap = gap,
                maxPerRow = slots.size
            ) { index, tileModifier ->
                CallPill(slots[index], modifier = tileModifier, order = index)
            }
            // Hang up apart under the row: its top 28 dp below the labels (the row 140 dp, Hang up 40 dp above the bottom).
            Spacer(Modifier.height(28.dp))
            Appear(order = slots.size) {
                EndCallButton(onCenter = { hangUpAt = it }, onClick = { onHangUp(hangUpAt) })
            }
        }
    }
}

/**
 * Google Phone 2025's pill in our glass: the medium wide icon toggle button (56 dp high, as wide as its tile in the
 * row), round at rest, a rounded rectangle when on, the pressed shape in between (IconToggleButton with its three
 * shapes), the label under it as CheckableLabeledButton gives it, at 14 sp (the words wrap, the pill grows):
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#init
 * Turned on, light spreads from the centre as CallControl's drop does (iOS's chosen control), in the toggle button's
 * checked container colour. Its motion is DialerTheme's expressive scheme: the press a fast spatial spring, the light, the
 * turn and the icon's growth the default spatial one, the fades the effects ones.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@Composable
private fun CallPill(button: CallButton, modifier: Modifier, order: Int) {
    val haptics = rememberHaptics()
    val accent = MaterialTheme.colorScheme.primary
    val motionScheme = MaterialTheme.motionScheme
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed) 0.92f else 1f, motionScheme.fastSpatialSpec(), label = "sink")
    val fill by animateFloatAsState(if (button.on) 1f else 0f, motionScheme.defaultSpatialSpec(), label = "fill")
    val turn = remember { Animatable(0f) }
    var turns by remember { mutableStateOf(0) }
    val turnSpec = motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(turns) { if (turns > 0) turn.animateTo(turns * 90f, turnSpec) }
    val alpha = if (button.enabled) 1f else 0.38f
    val shapes = remember {
        IconToggleButtonShapes(
            shape = MediumIconButtonTokens.ContainerShapeRound,
            pressedShape = MediumIconButtonTokens.PressedContainerShape,
            checkedShape = MediumIconButtonTokens.SelectedContainerShapeRound
        )
    }
    // Material 3 Expressive's toggle roles, from the theme in place (its Theme setting, a poster's dark scheme), never
    // the system's mode: ToggleButtonDefaults.colors(), checked its container FilledButtonTokens.SelectedContainerColor
    // (primary) under its content SelectedPressedLabelTextColor (onPrimary); off its content
    // UnselectedPressedLabelTextColor (onSurfaceVariant) over the glass standing for UnselectedContainerColor.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ToggleButton.kt#defaultToggleButtonColors
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledButtonTokens.kt#FilledButtonTokens
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ColorScheme.kt#fromToken
    val colors = ToggleButtonDefaults.colors()
    val wash = colors.containerColor(button.enabled, checked = true)

    Appear(order, modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MediumIconButtonTokens.ContainerHeight)
                    .graphicsLayer {
                        scaleX = sink
                        scaleY = sink
                    }
                    .then(if (button.motion == ControlMotion.WAVES && button.on) Modifier.soundWaves(accent) else Modifier)
            ) {
                IconToggleButton(
                    checked = button.on,
                    onCheckedChange = {
                        if (button.motion == ControlMotion.TURN) {
                            haptics.tick()
                            turns++
                        } else {
                            haptics.toggle(it)
                        }
                        button.onClick()
                    },
                    shapes = shapes,
                    modifier = Modifier.fillMaxWidth().height(MediumIconButtonTokens.ContainerHeight),
                    enabled = button.enabled,
                    interactionSource = press,
                    onLongClick = button.onLongPress?.let { long ->
                        {
                            haptics.firm()
                            long()
                        }
                    },
                    label = button.label
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        if (fill > 0.01f) {
                            drawCircle(wash, radius = hypot(size.width, size.height) / 2f * fill.coerceAtMost(1.05f), alpha = fill.coerceIn(0f, 1f))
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
                        Icon(
                            shown,
                            contentDescription = button.label,
                            tint = lerpColor(colors.contentColor(button.enabled, checked = false), colors.contentColor(button.enabled, checked = true), fill),
                            modifier = Modifier.size(MediumIconButtonTokens.IconSize).graphicsLayer { rotationZ = turn.value }
                        )
                    }
                }
                button.extra()
            }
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
                modifier = Modifier.fillMaxWidth(),
                label = "label"
            ) { text ->
                // The row's one size (14 sp, labelMedium) and line count, wrapping between words, centred: the kit's
                // TileLabel in its BalancedFlow.
                TileLabel(
                    text,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (button.on) FontWeight.SemiBold else FontWeight.Normal),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * The container colour of a toggle button, depending on [enabled] and [checked] (ToggleButtonColors' own is internal
 * to material3).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ToggleButton.kt#L1456-L1476
 */
@Stable
private fun ToggleButtonColors.containerColor(enabled: Boolean, checked: Boolean): Color {
    return when {
        enabled && checked -> checkedContainerColor
        enabled && !checked -> containerColor
        else -> disabledContainerColor
    }
}

/** The content colour of a toggle button, depending on [enabled] and [checked]. */
@Stable
private fun ToggleButtonColors.contentColor(enabled: Boolean, checked: Boolean): Color {
    return when {
        enabled && checked -> checkedContentColor
        enabled && !checked -> contentColor
        else -> disabledContentColor
    }
}

/**
 * Material 3 Expressive's medium icon button, wide: the tokens of the pills and of the pill Hang up is drawn in (the
 * container ContainerShapeRound is CornerFull, the pressed one PressedContainerShape CornerMedium, the selected one
 * SelectedContainerShapeRound CornerLarge).
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/MediumIconButtonTokens.kt#MediumIconButtonTokens
 * (ContainerShapeSquare, SelectedContainerShapeSquare, the default and narrow spaces and the outline width are not
 * ported: the pills are wide and round, never square, narrow or outlined.)
 */
private object MediumIconButtonTokens {
    val ContainerHeight = 56.dp
    val IconSize = 24.dp
    val WideLeadingSpace = 24.dp
    val WideTrailingSpace = 24.dp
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
 * A toggle button in our glass: Material's IconToggleButton with [shapes], its container drawn as CallControl's
 * drops are (glassZone, or the zone colour without glass) instead of a flat colour and a ripple, plus a long press.
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#IconToggleButton
 * (not ported: the overloads without [shapes] and the IconToggleButtonColors, the glass has its own colours; the
 * minimum 48 dp touch target, the pills are 56 dp high.)
 *
 * @param checked whether this button is toggled on or off
 * @param onCheckedChange called when this icon button is clicked
 * @param shapes the shapes that the icon toggle button will morph between depending on the user's interaction
 * @param enabled controls the enabled state of this icon button
 * @param interactionSource an optional hoisted source for observing the interactions of this icon button
 * @param content the content of this icon button, typically an Icon
 */
@Composable
private fun IconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shapes: IconToggleButtonShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    onLongClick: (() -> Unit)? = null,
    label: String,
    content: @Composable BoxScope.() -> Unit
) {
    @Suppress("NAME_SHADOWING")
    val interactionSource = interactionSource ?: remember { MutableInteractionSource() }
    IconToggleButtonImpl(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        shape = shapeForInteraction(checked, shapes, interactionSource),
        interactionSource = interactionSource,
        onLongClick = onLongClick,
        label = label,
        content = content
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IconToggleButtonImpl(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape,
    onLongClick: (() -> Unit)? = null,
    label: String,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalGlass.current
    val base = modifier.clip(shape)
    Box(
        modifier = (if (glass != null) base.glassZone(shape, glass, lens = 1.3f) else base.background(MaterialTheme.colorScheme.zone))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onLongClick = onLongClick,
                onClick = { onCheckedChange(!checked) }
            ),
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
 * spring ([modifier] is the place its parent gives it, a tile's in the pills' row).
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@Composable
fun Appear(order: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val rise = remember { Animatable(0f) }
    val defaultSpatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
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
    labelShown: Boolean = true,
    onClick: () -> Unit
) {
    // The round drop [diameter] wide, its icon a little over a third of it; the label 8 dp under it, as
    // CheckableLabeledButton.init's labelParams.topMargin (the grid's own sizes left with the pills, CallPill).
    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-22.2/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#init
    val iconSize = diameter
    val imageSize = iconSize * 0.36f
    val haptics = rememberHaptics()
    val glass = LocalGlass.current
    val accent = MaterialTheme.colorScheme.primary
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // DialerTheme's expressive scheme, as CallPill: the press fast spatial, the light and the turn default spatial.
    val motionScheme = MaterialTheme.motionScheme
    val sink by animateFloatAsState(if (pressed) 0.88f else 1f, motionScheme.fastSpatialSpec(), label = "sink")
    val fill by animateFloatAsState(if (on) 1f else 0f, motionScheme.defaultSpatialSpec(), label = "fill")
    val turn = remember { Animatable(0f) }
    var turns by remember { mutableStateOf(0) }
    val turnSpec = motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(turns) { if (turns > 0) turn.animateTo(turns * 90f, turnSpec) }
    val alpha = if (enabled) 1f else 0.38f

    Appear(order) {
        // At least the drop and a margin wide, never a fixed width around words: the label wraps in the room it is given.
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = iconSize + if (labelShown) 16.dp else 0.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = sink
                        scaleY = sink
                    }
                    .then(if (motion == ControlMotion.WAVES && on) Modifier.soundWaves(accent) else Modifier)
            ) {
                val base = Modifier.size(iconSize).clip(CircleShape)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = (if (glass != null) base.glassZone(CircleShape, glass, lens = 1.3f) else base.background(MaterialTheme.colorScheme.zone))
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
                ) {
                    // Light spreading from the centre, under the icon (iOS's chosen control), in the toggle roles of
                    // the theme in place, as CallPill's (ToggleButtonDefaults.colors()).
                    val colors = ToggleButtonDefaults.colors()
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
                            contentDescription = label,
                            tint = lerpColor(colors.contentColor(enabled, checked = false), colors.contentColor(enabled, checked = true), fill),
                            modifier = Modifier.size(imageSize).graphicsLayer { rotationZ = turn.value }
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
                    // labelMedium (14 sp) in every case, never smaller, never cut: lines break between words, centred,
                    // as many as the words need (the kit's TileLabel, in the width its row gives it).
                    TileLabel(
                        text,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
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
    if (!expanded) return
    MenuAbove {
        GlassMenu(expanded = true, onDismissRequest = onDismissRequest, contentOffset = MenuAboveOffset) {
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
    if (!expanded) return
    MenuAbove {
        GlassMenu(expanded = true, onDismissRequest = onDismissRequest, contentOffset = MenuAboveOffset) {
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
