package com.yaz.dialer.feature.call

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.DropdownMenuItem
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.core.call.EFFECTS
import com.yaz.dialer.ui.effects.ScreenEffect
import com.yaz.dialer.ui.effects.ScreenKind
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.customColors

/**
 * A video call over its pictures, keeping out of the way of the person:
 * one line at the top (the lock, who, how long), and at the bottom right
 * Hang up beside one button that unfolds the other controls upwards.
 */
@Composable
fun VideoCallLayer(
    state: CallsState,
    call: CallInfo,
    actions: CallStore,
    onAddCall: () -> Unit,
    onHangUp: () -> Unit
) {
    val haptics = rememberHaptics()
    var open by rememberSaveable(call.id) { mutableStateOf(false) }
    // The effect playing over the call: chosen here, or sent from the other side.
    var playing by remember(call.id) { mutableStateOf<Pair<ScreenKind, Long>?>(null) }
    LaunchedEffect(call.id) {
        actions.effects.collect { (id, kind) -> if (id == call.id) playing = kind to System.nanoTime() }
    }
    Box(Modifier.fillMaxSize()) {
        playing?.let { (kind, at) ->
            androidx.compose.runtime.key(at) { ScreenEffect(kind, "", null) { playing = null } }
        }
        // Unfolded, a touch on the picture folds the controls away.
        if (open) Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptics.tick()
                open = false
            }
        )
        // The name and the timer over the other person's film stand on LineageOS's dark layer: edge to edge from the
        // top, whole down to the words' last line, then fading out below them. It takes no touch.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/commontheme/res/values/colors.xml#videocall_overlay_background_color
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .drawBehind {
                    val words = (size.height - VideoScrimFade.toPx()) / size.height
                    drawRect(Brush.verticalGradient(0f to VideocallOverlayBackground, words to VideocallOverlayBackground, 1f to Color.Transparent))
                }
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 12.dp, start = 24.dp, end = 24.dp, bottom = VideoScrimFade)
        ) { TopLine(call) }
        // Hang up and the controls are the pane their menus open above (MenuAbove), never over a button.
        val menuPane = remember { MenuPane() }
        CompositionLocalProvider(LocalMenuPane provides menuPane) {
        // The one-handed side as FlorisBoard's ImeUi reads it: END for a right hand, the controls at the bottom end;
        // START (Settings' Left-handed), at the bottom start, the same gap from that edge. The order follows the side,
        // as ImeUi emits its panel before the keyboard for END and after it for START: END, Hang up then the controls
        // against the edge; START, the controls against the edge then Hang up inside.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
        // not ported: OneHandedPanel's own content, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed:
        // only the order and corner change), the portrait-only test, the Ltr provided around the row, SnyggBox,
        // bottomOffset
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .align(if (oneHandedMode == OneHandedMode.START) Alignment.BottomStart else Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    start = if (oneHandedMode == OneHandedMode.START) 20.dp else 0.dp,
                    end = if (oneHandedMode == OneHandedMode.END) 20.dp else 0.dp,
                    bottom = 24.dp
                )
                .menuPane(menuPane)
        ) {
            val hangUp: @Composable () -> Unit = { Appear(order = 0) {
                GlassCallButton(
                    icon = AppIcons.CallEnd,
                    label = "Hang up",
                    color = customColors().hangUpFill.accent,
                    contentColor = customColors().hangUpFill.onAccent,
                    size = VideoButton,
                    labelShown = false,
                    onClick = onHangUp
                )
            } }
            val controls: @Composable () -> Unit = { Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // The controls unfold upwards: the height on DialerTheme's default spatial spring, the fades on its effects
                // specs (the expressive scheme).
                // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                val motionScheme = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = open,
                    enter = fadeIn(motionScheme.defaultEffectsSpec()) + expandVertically(motionScheme.defaultSpatialSpec(), expandFrom = Alignment.Bottom),
                    exit = fadeOut(motionScheme.fastEffectsSpec()) + shrinkVertically(motionScheme.defaultSpatialSpec(), shrinkTowards = Alignment.Bottom)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(bottom = 14.dp)
                    ) { Unfolded(state, call, actions, onAddCall) }
                }
                Appear(order = 1) {
                    CallControl(
                        icon = if (open) AppIcons.Close else AppIcons.MoreVert,
                        label = if (open) "Fewer controls" else "Controls",
                        on = open,
                        diameter = VideoButton,
                        labelShown = false
                    ) { open = !open }
                }
            } }
            if (oneHandedMode == OneHandedMode.END) hangUp()
            controls()
            if (oneHandedMode == OneHandedMode.START) hangUp()
        }
        }
    }
}

/** The controls a video call keeps folded: the nearest to the thumb first, from the bottom up. */
@Composable
private fun Unfolded(state: CallsState, call: CallInfo, actions: CallStore, onAddCall: () -> Unit) {
    val camera by actions.camera.collectAsState()
    var routes by remember { mutableStateOf(false) }
    val choice = state.routes.any { it.kind == AudioRoute.Kind.BLUETOOTH || it.kind == AudioRoute.Kind.WIRED }
    val route = state.route
    // Built top to bottom; each rises after the one below it.
    // Over the messaging app's encrypted line, a screen effect played on both phones.
    if (call.encrypted) {
        var choosing by remember { mutableStateOf(false) }
        CallControl(
            AppIcons.Sparkles, "Effects", on = choosing, order = 5, diameter = SmallButton, labelShown = false,
            extra = {
                EffectChoices(expanded = choosing, onPick = { kind ->
                    choosing = false
                    actions.effect(call.id, kind)
                }, onDismissRequest = { choosing = false })
            }
        ) { choosing = !choosing }
    }
    if (state.secondary == null && !call.encrypted) {
        CallControl(AppIcons.AddCall, "Add call", on = false, motion = ControlMotion.TURN, order = 4, diameter = SmallButton, labelShown = false, onClick = onAddCall)
    }
    if (camera.on) {
        CallControl(AppIcons.CameraSwitch, "Switch camera", on = false, motion = ControlMotion.TURN, order = 3, diameter = SmallButton, labelShown = false) {
            actions.camera(call.id, camera.copy(front = !camera.front))
        }
    }
    CallControl(
        icon = routeIcon(route?.kind),
        label = route?.label ?: "Speaker",
        on = route != null && route.kind != AudioRoute.Kind.EARPIECE,
        order = 2,
        diameter = SmallButton,
        labelShown = false,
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
    CallControl(
        icon = if (camera.on) AppIcons.Videocam else AppIcons.VideocamOff,
        label = if (camera.on) "Camera off" else "Camera on",
        on = !camera.on,
        order = 1,
        diameter = SmallButton,
        labelShown = false
    ) { actions.camera(call.id, camera.copy(on = !camera.on)) }
    CallControl(
        icon = if (state.muted) AppIcons.MicOff else AppIcons.Mic,
        label = if (state.muted) "Unmute" else "Mute",
        on = state.muted,
        enabled = call.canMute,
        order = 0,
        diameter = SmallButton,
        labelShown = false
    ) { actions.mute(!state.muted) }
}

/**
 * White text with a soft black shadow, so it reads over any picture as FaceTime and WhatsApp draw
 * names over video. Compose text shadow:
 * https://developer.android.com/develop/ui/compose/text/style-text#add-shadow
 */
internal fun videoTextStyle(base: TextStyle): TextStyle =
    base.copy(color = Color.White, shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), offset = Offset(0f, 2f), blurRadius = 8f))

/** Who, and how long, as plain text over the video (it does nothing when touched, so no zone): the lock in front when the line is encrypted. */
@Composable
private fun TopLine(call: CallInfo) {
    Appear(order = 0) {
        val style = videoTextStyle(MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (call.encrypted) {
                Icon(AppIcons.Lock, contentDescription = "End-to-end encrypted", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            // The name whole, never cut: the kit's WholeText (ui/component/GroupLabelSize.kt), a word wider than its room
            // shrinking last, then a second line, as the call screen's name.
            WholeText(call.title, style = style, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(16.dp))
            if (call.phase == CallPhase.ACTIVE) RollingText(elapsed(call.connectedAt), style)
            else Text(if (call.connecting) "Connecting" else "Calling", style = style)
        }
    }
}

/** The room under the video call's words where their dark layer fades out. */
private val VideoScrimFade = 32.dp

private val VideoButton = 60.dp
private val SmallButton = 52.dp

/**
 * The effects offered, as Frontr's menus: the kit's GlassMenu on the Effects button (its own window, the screen dimmed,
 * a tap outside or Back closes it), one DropdownMenuGroup, each effect a DropdownMenuItem, its glyph leading and its
 * name, the row centred; the pick ticks (the kit's item). Above the controls, 8 dp from them, as every menu of the call
 * ([MenuAbove]).
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/ui/component/GlassMenu.kt#GlassMenu
 * not ported: GlassMenu (the kit's copy in ui/component, called as it is)
 */
@Composable
private fun EffectChoices(expanded: Boolean, onPick: (ScreenKind) -> Unit, onDismissRequest: () -> Unit) {
    // The open state given to GlassMenu, whose MutableTransitionState keeps the menu while it leaves (point 120).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopup
    MenuAbove {
        GlassMenu(expanded = expanded, onDismissRequest = onDismissRequest, contentOffset = MenuAboveOffset) {
            DropdownMenuGroup(index = 0, count = 1) {
                EFFECTS.forEach { kind ->
                    DropdownMenuItem(
                        text = nameOf(kind),
                        onClick = { onPick(kind) },
                        leadingIcon = { Text(glyphOf(kind), style = MaterialTheme.typography.titleLarge) }
                    )
                }
            }
        }
    }
}

private fun glyphOf(kind: ScreenKind) = when (kind) {
    ScreenKind.CONFETTI -> "\uD83C\uDF8A"
    ScreenKind.BALLOONS -> "\uD83C\uDF88"
    ScreenKind.FIREWORKS -> "\uD83C\uDF86"
    ScreenKind.LOVE -> "\u2764\uFE0F"
    ScreenKind.STARS -> "\u2728"
    ScreenKind.CELEBRATION -> "\uD83C\uDF89"
    ScreenKind.LASERS -> "\u26A1"
    else -> ""
}

private fun nameOf(kind: ScreenKind) = when (kind) {
    ScreenKind.CONFETTI -> "Confetti"
    ScreenKind.BALLOONS -> "Balloons"
    ScreenKind.FIREWORKS -> "Fireworks"
    ScreenKind.LOVE -> "Love"
    ScreenKind.STARS -> "Stars"
    ScreenKind.CELEBRATION -> "Celebration"
    ScreenKind.LASERS -> "Lasers"
    else -> ""
}
