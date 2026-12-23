package com.yaz.dialer.feature.call

import com.yaz.dialer.ui.component.GlassWave
import com.yaz.dialer.ui.component.drawGlassWave

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import com.yaz.dialer.ui.glass.glassFloating
import com.yaz.dialer.ui.glass.LocalGlassBackdrop
import com.yaz.dialer.ui.glass.LocalGlass
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.yaz.dialer.feature.main.TitleGap
import com.yaz.dialer.feature.main.ActionsSpacing
import com.yaz.dialer.ui.component.TopActionSize
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.NetworkAlert
import com.yaz.dialer.core.network.Protection
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.theme.ColorRoles
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.customColors
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay

private enum class Shape { RING, SMALL, OPEN }

/** The island's corners: one radius for every shape, the one Android's blur behind it takes too. */
val IslandCorner = 30.dp

/**
 * The call island: the call in progress, kept at the top of the screen
 * while its screen is not in front (in the app, and over the other apps
 * when the user allowed it). A pane of glass in the wallpaper's tones
 * that comes out of the camera: ringing, it holds who calls with Decline
 * and Answer; taken, it folds into the time and the voice's waves; a tap
 * goes back to the call screen, a long press opens mute, speaker and hang
 * up; it closes back into the camera when the call ends ([leaving]). Each
 * change of shape moves on the theme's springs; each button lets a wave of its colour
 * run through the glass, as on the call screen.
 *
 * [room] is the width it may take; [blurred] says Android blurs what lies
 * behind its window, so the glass can be clear. Inside the app, it is the
 * app's own glass ([overlay] false).
 */
/**
 * Which island this is: inside the app, or one of the two windows over
 * other apps. Over other apps no window ever changes width (Android moves
 * a window and draws its content a frame apart, and blurs the whole
 * window): the wide one holds the ringing call and the opened controls,
 * the pill holds the call going on, and they hand the island over at the
 * pill's exact place, the glass frosted for that instant.
 */
enum class IslandRole { IN_APP, WIDE, PILL }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallIsland(
    state: CallsState,
    call: CallInfo,
    photo: String?,
    actions: CallStore,
    onOpenScreen: (IslandSpot) -> Unit,
    room: Dp,
    opened: Boolean,
    onOpened: (Boolean) -> Unit,
    role: IslandRole = IslandRole.IN_APP,
    blurred: Boolean = false,
    active: Boolean = true,
    handOff: Boolean = false,
    leaving: Boolean = false,
    onGone: () -> Unit = {},
    onGlass: (Float) -> Unit = {},
    onFolded: () -> Unit = {}
) {
    val haptics = rememberHaptics()
    val overlay = role != IslandRole.IN_APP
    val asked = when {
        call.phase == CallPhase.RINGING -> Shape.RING
        opened -> Shape.OPEN
        else -> Shape.SMALL
    }
    val shape = if (role == IslandRole.PILL) Shape.SMALL else asked
    // Opened, it folds back by itself after a few quiet seconds; each touch starts them again.
    var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(opened, touched, active) {
        if (opened && active && role != IslandRole.PILL) {
            delay(4500)
            onOpened(false)
        }
    }
    // Felt only for what the user did, and for what the other side does
    // while the call is out of sight: picked up, or hung up on them.
    var byMe by remember(call.id) { mutableStateOf(false) }
    var lastPhase by remember(call.id) { mutableStateOf(call.phase) }
    LaunchedEffect(call.phase) {
        if (role != IslandRole.PILL) {
            if (call.phase == CallPhase.ACTIVE && lastPhase == CallPhase.DIALING) haptics.done()
            if (call.phase == CallPhase.ENDED && lastPhase != CallPhase.ENDED && !byMe) haptics.firm()
        }
        lastPhase = call.phase
    }

    // Sizes follow the screen: as wide as it allows when it asks something,
    // a centred pill of two thirds while the call goes on.
    val wide = min(room * 0.94f, 460.dp)
    // The island's heights are minimums (84, 140, 60 dp, the design): the glass grows when its text does
    // (the 200 % font), by the line heights of what it holds in the current scale, as heightIn(min) would;
    // https://developer.android.com/develop/ui/compose/accessibility/scalable-content
    val typo = MaterialTheme.typography
    val scaled = androidx.compose.ui.platform.LocalDensity.current
    fun lineOf(style: androidx.compose.ui.text.TextStyle) = with(scaled) { style.lineHeight.toDp() }
    val ringHeight = maxOf(84.dp, lineOf(typo.labelMedium) + lineOf(typo.titleLarge) + 24.dp)
    // Opened, the name and the clock under it (as the small shape holds them): their two lines beside the 36 dp face.
    val openHeight = maxOf(140.dp, maxOf(36.dp, lineOf(typo.titleMedium) + lineOf(typo.titleSmall)) + 56.dp + 24.dp + 8.dp)
    // The small shape is islandSmall's: the same size TabFrame keeps for the name's place and the call screen folds onto.
    val small = islandSmall(room)
    fun sizeOf(s: Shape) = when (s) {
        Shape.RING -> DpSize(wide, ringHeight)
        Shape.OPEN -> DpSize(wide, openHeight)
        Shape.SMALL -> DpSize(small.width, small.height)
    }
    val target = sizeOf(shape)
    // The wave a button lets go: answering, it settles away into the call;
    // declining or hanging up, it stays until the island goes; a toggle's
    // ripple fades as it spreads.
    var wave by remember(call.id) { mutableStateOf<IslandWave?>(null) }
    val waveProgress = remember(call.id) { Animatable(0f) }
    val waveAlpha = remember(call.id) { Animatable(1f) }
    // Every move of the island is DialerTheme's expressive scheme: what spreads, moves or changes size its default
    // spatial spring, a pop or a press its fast spatial one, a fade, a colour or the frost its effects specs.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    val motionScheme = MaterialTheme.motionScheme
    LaunchedEffect(wave) {
        val w = wave ?: return@LaunchedEffect
        waveProgress.snapTo(0f)
        waveAlpha.snapTo(1f)
        when (w.kind) {
            WaveKind.STAY -> waveProgress.animateTo(1f, motionScheme.defaultSpatialSpec())
            WaveKind.SETTLE -> {
                waveProgress.animateTo(1f, motionScheme.defaultSpatialSpec())
                waveAlpha.animateTo(0f, motionScheme.defaultEffectsSpec())
            }
            WaveKind.RIPPLE -> {
                launch { waveAlpha.animateTo(0f, motionScheme.defaultEffectsSpec()) }
                waveProgress.animateTo(1f, motionScheme.defaultSpatialSpec())
            }
        }
    }
    // It drops out of the top to its height on the scheme's default spatial
    // spring, whose own damping is its only bounce (no height of ours past
    // the target: requests.md point 172), the glass clearing in meanwhile. Over other
    // apps the glass frosts while the island changes width ([frost]), as
    // Android's blur covers the whole window and not the island alone.
    // Inside the app it is born a drop, a third of its width, and stretches into the pill.
    val width = remember { Animatable(if (role == IslandRole.IN_APP) target.width.value * 0.3f else target.width.value) }
    val height = remember { Animatable(60f) }
    val pinch = remember { Animatable(0.92f) }
    val shown = remember { Animatable(0f) }
    val frost = remember { Animatable(0f) }
    val motion = motionScheme.defaultSpatialSpec<Float>()
    // A move of the island's size: MotionScheme.expressive's defaultSpatialSpec, read from the theme.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    // not ported: expressive (the theme's MotionScheme.expressive(), in app/src/main/java/com/yaz/dialer/ui/theme/Theme.kt#DialerTheme)
    suspend fun pop(to: Float) {
        height.animateTo(to, motionScheme.defaultSpatialSpec())
    }
    LaunchedEffect(target, leaving, active) {
        when {
            leaving -> {
                if (!active) return@LaunchedEffect
                // Declined or hung up from here: the red wave first fills the glass, waited for no longer than the
                // wave itself takes (its STAY spread, the default spatial spec, read from the scheme).
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#CallIsland
                if (wave?.kind == WaveKind.STAY) {
                    withTimeoutOrNull(motionScheme.defaultSpatialSpec<Float>().getDurationMillis().toLong()) {
                        snapshotFlow { waveProgress.value }.first { it >= 0.9f }
                    }
                }
                launch { height.animateTo(60f, motion) }
                launch { pinch.animateTo(0.94f, motionScheme.defaultSpatialSpec()) }
                shown.animateTo(0f, motionScheme.fastEffectsSpec())
                onGone()
            }
            // Resting out of sight, at the pill's size, ready to take the island over.
            !active -> {
                delay(48)
                shown.snapTo(0f)
                frost.snapTo(1f)
                width.snapTo(target.width.value)
                height.snapTo(target.height.value)
                wave = null
            }
            handOff -> {
                // Taken over at the same place and size: no fade, the glass clears or widens.
                shown.snapTo(1f)
                pinch.snapTo(1f)
                frost.snapTo(1f)
                if (role == IslandRole.PILL) {
                    height.snapTo(target.height.value)
                    delay(48)
                    frost.animateTo(0f, motionScheme.defaultEffectsSpec())
                } else {
                    launch { pop(target.height.value) }
                    width.animateTo(target.width.value, motionScheme.defaultSpatialSpec())
                    frost.animateTo(0f, motionScheme.defaultEffectsSpec())
                }
            }
            else -> {
                launch { shown.animateTo(1f, motionScheme.defaultEffectsSpec()) }
                launch { pinch.animateTo(1f, motionScheme.defaultSpatialSpec()) }
                launch { pop(target.height.value) }
                val narrowing = role == IslandRole.WIDE && width.value != target.width.value
                if (narrowing) frost.animateTo(1f, motionScheme.fastEffectsSpec()) else if (role == IslandRole.PILL) frost.snapTo(0f)
                width.animateTo(target.width.value, motionScheme.defaultSpatialSpec())
                if (role == IslandRole.WIDE && shape == Shape.SMALL) {
                    // Folded to the pill's place: once the answer's wave has settled, the pill takes over, waited for no
                    // longer than that wave takes (its SETTLE: the spread on the default spatial spec, then the fade on
                    // the default effects spec, read from the scheme).
                    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#CallIsland
                    val settle = motionScheme.defaultSpatialSpec<Float>().getDurationMillis() + motionScheme.defaultEffectsSpec<Float>().getDurationMillis()
                    withTimeoutOrNull(settle.toLong()) { snapshotFlow { wave == null || waveAlpha.value <= 0.05f }.first { it } }
                    onFolded()
                } else if (frost.value > 0f) frost.animateTo(0f, motionScheme.defaultEffectsSpec())
            }
        }
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Where the island is in its window: the call screen grows out of it.
    val view = androidx.compose.ui.platform.LocalView.current
    var spot by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    fun let(color: Color, kind: WaveKind, at: Offset) {
        wave = IslandWave(GlassWave(color, at - origin), kind)
    }
    // The call went onto 2G: out of sight of the call screen, a wave of red
    // runs through the glass and the phone gives a refusal, felt at the ear.
    val protocol = callProtocol(call)
    val twoG = protocol?.let(CellProtection::protectionOf) == Protection.UNPROTECTED
    val alarm = MaterialTheme.colorScheme.error
    // Answer green and hang up red as the theme's custom colours (CustomColors.kt).
    val custom = customColors()
    rememberNetworkChange(call, protocol) {
        if (it == NetworkAlert.Change.DOWN && active && !leaving) {
            haptics.reject()
            wave = IslandWave(GlassWave(alarm, Offset(width.value * density.density / 2f, height.value * density.density / 2f)), WaveKind.RIPPLE)
        }
    }
    // A tap on the island itself dips it, like a key pressed.
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    // Android's blur behind the window follows the glass: in and out, and off while frosted.
    LaunchedEffect(Unit) { snapshotFlow { shown.value * (1f - frost.value) }.collect(onGlass) }

    val corner = RoundedCornerShape(IslandCorner)
    val look = LocalGlass.current
    val backdrop = LocalGlassBackdrop.current
    val scheme = MaterialTheme.colorScheme
    // Over other apps, the window keeps its width: the widest shape's, or the pill's.
    Box(Modifier.width(if (overlay) (if (role == IslandRole.WIDE) wide else target.width) else width.value.dp).height(height.value.dp), contentAlignment = Alignment.TopCenter) {
    Box(
        Modifier
            .size(width.value.dp, height.value.dp)
            .onGloballyPositioned { origin = it.positionInRoot(); spot = it.boundsInRoot() }
            .graphicsLayer {
                alpha = shown.value
                // Never past 1: over other apps, the window would cut it.
                scaleX = pinch.value.coerceAtMost(1f) * press.value
                scaleY = press.value
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            .clip(corner)
            .then(
                if (!overlay && look != null && backdrop != null) Modifier.glassFloating(backdrop, corner, look, tint = look.zoneTint, lens = 1.2f)
                else Modifier.islandGlass(scheme, clear = overlay && blurred, frost = { frost.value })
            )
            // A tap: back to the call. Held: its quick controls, without leaving the app in front.
            .combinedClickable(
                enabled = active,
                onClick = {
                    haptics.tick()
                    scope.launch {
                        press.animateTo(0.96f, motionScheme.fastSpatialSpec())
                        press.animateTo(1f, motionScheme.fastSpatialSpec())
                    }
                    onOpenScreen(IslandSpot(view, spot))
                },
                onLongClick = {
                    if (shape != Shape.RING) {
                        haptics.firm()
                        // The pill frosts first, so the wide island takes over unseen.
                        if (role == IslandRole.PILL) scope.launch {
                            frost.animateTo(1f, motionScheme.fastEffectsSpec())
                            onOpened(true)
                        } else onOpened(!opened)
                    }
                },
                onClickLabel = "Back to the call",
                onLongClickLabel = "The call's controls"
            ),
        contentAlignment = Alignment.Center
    ) {
      // Its own window over other apps provides no text colour: given here, for dark mode too.
      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onSurface) {
        // The glass changes size; what it holds fades across, each laid out at its own final size.
        // The new content grows from MaterialFadeThrough's start scale.
        // https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/transition/MaterialFadeThrough.java#L33
        AnimatedContent(
            shape,
            transitionSpec = {
                (fadeIn(motionScheme.defaultEffectsSpec()) + scaleIn(motionScheme.defaultSpatialSpec(), initialScale = 0.92f)) togetherWith fadeOut(motionScheme.fastEffectsSpec()) using
                    androidx.compose.animation.SizeTransform(clip = false) { _, _ -> androidx.compose.animation.core.snap() }
            },
            modifier = Modifier.wrapContentSize(unbounded = true),
            label = "island"
        ) { now ->
            Box(Modifier.requiredSize(sizeOf(now)), contentAlignment = Alignment.Center) {
                when (now) {
                    Shape.RING -> Ringing(call, photo, twoG, onDecline = { at ->
                        byMe = true
                        haptics.reject()
                        let(custom.hangUpFill.accent, WaveKind.STAY, at)
                        actions.decline(call.id)
                    }, onAnswer = { at ->
                        haptics.firm()
                        let(custom.answerFill.accent, WaveKind.SETTLE, at)
                        actions.answer(call.id)
                        // A video call answered: its screen at once, where the camera starts and the other side is seen.
                        if (call.video) onOpenScreen(IslandSpot(view, spot))
                    })
                    Shape.SMALL -> Small(call, photo, twoG)
                    Shape.OPEN -> Open(state, call, photo, actions, twoG, onWave = { color, kind, at ->
                        touched++
                        if (kind == WaveKind.STAY) byMe = true
                        let(color, kind, at)
                    })
                }
            }
        }
        wave?.let { w ->
            Canvas(Modifier.matchParentSize()) { drawGlassWave(w.glass, waveProgress.value, waveAlpha.value) }
        }
      }
    }
    }
}

/**
 * The glass's body: the wallpaper's surface tone touched by its accent,
 * clear when Android blurs what lies behind, nearly solid when it cannot
 * (battery saver, or blur off) and while it changes width ([frost]); a
 * glow of the accent from below. No light on its top nor rim around it:
 * the glass lives inside its shape.
 */
private fun Modifier.islandGlass(scheme: androidx.compose.material3.ColorScheme, clear: Boolean, frost: () -> Float = { 0f }) = drawBehind {
    val dark = scheme.surface.luminance() < 0.5f
    val body = androidx.compose.ui.graphics.lerp(scheme.surfaceContainerHigh, scheme.primary, if (dark) 0.16f else 0.14f)
    val see = if (clear) (if (dark) 0.50f else 0.42f) else 0.95f
    drawRect(body.copy(alpha = see + (0.97f - see).coerceAtLeast(0f) * frost()))
    drawRect(
        Brush.radialGradient(
            listOf(scheme.primary.copy(alpha = if (dark) 0.24f else 0.16f), Color.Transparent),
            center = Offset(size.width / 2, size.height * 1.1f),
            radius = size.width * 0.55f
        )
    )
}

@Composable
private fun Ringing(call: CallInfo, photo: String?, twoG: Boolean, onDecline: (Offset) -> Unit, onAnswer: (Offset) -> Unit) {
    val custom = customColors()
    // The row as FlorisBoard's ImeUi row: Decline and Answer laid after the face and the words for END (a right hand,
    // Answer outermost at the end), before them for START (Settings' Left-handed: Answer outermost at the start, then
    // Decline), each keeping its own layout.
    // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
    // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the portrait-only
    // test, the Ltr provided around the row, SnyggBox, bottomOffset
    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp)
    ) {
        val decline: @Composable () -> Unit = {
            Round(AppIcons.CallEnd, "Decline", custom.hangUpFill, modifier = Modifier.width(68.dp).height(54.dp), onClick = onDecline)
        }
        val answer: @Composable () -> Unit = {
            Round(if (call.video) AppIcons.Videocam else AppIcons.Call, "Answer", custom.answerFill, modifier = Modifier.width(68.dp).height(54.dp), onClick = onAnswer)
        }
        if (oneHandedMode == OneHandedMode.START) {
            answer()
            Spacer(Modifier.width(10.dp))
            decline()
            Spacer(Modifier.width(12.dp))
        }
        ContactAvatar(call.title, photo, 52.dp, look = com.yaz.dialer.ui.component.rememberLook(call.number).value)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (call.encrypted) {
                    Icon(AppIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                }
                // A call from abroad says from where, and the time there.
                val from = com.yaz.dialer.ui.component.placeWords(com.yaz.dialer.ui.component.rememberPlace(call.number), known = call.name != null)
                    ?.takeIf { it.name != null || it.time != null }
                // The time first: cut short, the place goes, never the hour.
                if (from?.night == true) {
                    Icon(AppIcons.Night, contentDescription = "Night there", tint = custom.night.accent, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(3.dp))
                }
                // A status on one line at labelMedium, 14 sp, never smaller (ReadableMinSize, the floor of every
                // autosize ladder); past the room left it ends in an ellipsis
                // (TextAutoSize.StepBased, https://developer.android.com/develop/ui/compose/text/autosize).
                // The label as BottomRow#getLabelForPhoneNumber gives it: the location (here with its hour); else, when
                // a name shows (nameIsNumber false), the number; else nothing, the empty line keeping its room.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getLabelForPhoneNumber
                // not ported: getInfo, Info, isIncoming (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#BottomRow)
                // not ported: primaryInfo.label() (platform: Telecom gives no number type)
                val status = MaterialTheme.typography.labelMedium
                // PrimaryInfo as the call screen fills it: no number for a conference, nameIsNumber for a caller unnamed.
                val number = call.number.takeUnless { call.isConference }
                val nameIsNumber = call.name == null && !call.isConference
                val label = from?.let { listOfNotNull(it.time?.removeSuffix(" there"), it.name).joinToString(", ") }
                    ?: if (call.encrypted) (if (call.video) "Encrypted video" else "Encrypted") else if (call.video) "Video"
                    else if (!nameIsNumber && !number.isNullOrEmpty()) number else null
                // The number reads left to right in every language (the call screen's bottom row).
                val labelStyle = status.copy(color = if (from?.night == true) custom.night.accent else MaterialTheme.colorScheme.onSurfaceVariant)
                BasicText(
                    label.orEmpty(),
                    style = if (label != null && label == number) labelStyle.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr) else labelStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = com.yaz.dialer.ui.component.ReadableMinSize, maxFontSize = status.fontSize, stepSize = 0.5.sp)
                )
                if (twoG) TwoG()
            }
            IslandName(call.title, MaterialTheme.typography.titleLarge)
        }
        if (oneHandedMode == OneHandedMode.END) {
            decline()
            Spacer(Modifier.width(10.dp))
            answer()
        }
    }
}

/**
 * The name in the island's fixed shape, on one line, scrolling when it is longer than its room: the model's one line
 * status text of a call (singleLine, ellipsize marquee; its status line, not its name), by Compose's basicMarquee.
 * In a picture (inspection mode) it stays still, clipped.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/res/layout/incall_contactgrid_top_row.xml#contactgrid_status_text
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/BasicMarquee.kt#basicMarquee
 * not ported: basicMarquee (platform: Foundation's own modifier, called as it is)
 */
@Composable
private fun IslandName(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val still = LocalInspectionMode.current
    Text(
        text,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = if (still) modifier else modifier.basicMarquee()
    )
}

// Narrower than the small shape's design width (islandSmall's SmallDesignWidth: a top row with little room), the waves
// leave and the name and the clock keep their room.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#Small
@Composable
private fun Small(call: CallInfo, photo: String?, twoG: Boolean) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // In pixels, as requiredSize rounds the shape's width.
        val waves = constraints.maxWidth >= with(androidx.compose.ui.platform.LocalDensity.current) { SmallDesignWidth.roundToPx() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 18.dp)
        ) {
            ContactAvatar(call.title, photo, 40.dp, look = com.yaz.dialer.ui.component.rememberLook(call.number).value)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                IslandName(call.title, MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val answer = customColors().answer.accent
                    Icon(if (call.encrypted) AppIcons.Lock else AppIcons.Call, contentDescription = if (call.encrypted) "Encrypted" else null, tint = answer, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    // The clock on one line, as the Chronometer's single line.
                    clockOf(call)?.let { Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = answer, maxLines = 1) }
                    if (twoG) TwoG()
                }
            }
            // Tagged so a test finds whether they are drawn (a Canvas has no node of its own).
            if (waves) Box(Modifier.testTag(WavesTag)) { Waves(live = call.phase == CallPhase.ACTIVE) }
        }
    }
}

@Composable
private fun Open(state: CallsState, call: CallInfo, photo: String?, actions: CallStore, twoG: Boolean, onWave: (Color, WaveKind, Offset) -> Unit) {
    val haptics = rememberHaptics()
    val speaker = state.route?.kind == AudioRoute.Kind.SPEAKER
    val accent = MaterialTheme.colorScheme.primary
    val custom = customColors()
    Column(
        verticalArrangement = Arrangement.SpaceEvenly,
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // As the small shape: the name alone on its line, the whole row between the face and the waves its own, the
        // clock (and 2G) on the line under it.
        Row(verticalAlignment = Alignment.CenterVertically) {
            ContactAvatar(call.title, photo, 36.dp, look = com.yaz.dialer.ui.component.rememberLook(call.number).value)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                IslandName(call.title, MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    clockOf(call)?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = custom.answer.accent, maxLines = 1) }
                    if (twoG) TwoG()
                }
            }
            Waves(live = call.phase == CallPhase.ACTIVE)
        }
        // Three capsules sharing the whole width: no empty glass between them.
        // The capsules as FlorisBoard's ImeUi row: Mute, Speaker, Hang up from the start for END (a right hand, Hang up
        // outermost at the end), the same three from the end for START (Settings' Left-handed: Hang up, Speaker, Mute),
        // each keeping its own layout.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
        // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (the capsules keep their weight), the
        // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            val wide = Modifier.weight(1f).height(56.dp)
            val mute: @Composable () -> Unit = {
                Round(if (state.muted) AppIcons.MicOff else AppIcons.Mic, if (state.muted) "Unmute" else "Mute", null, on = state.muted, modifier = wide) { at ->
                    haptics.toggle(!state.muted)
                    onWave(accent, WaveKind.RIPPLE, at)
                    actions.mute(!state.muted)
                }
            }
            val hangUp: @Composable () -> Unit = {
                Round(AppIcons.CallEnd, "Hang up", custom.hangUpFill, modifier = wide) { at ->
                    haptics.reject()
                    onWave(custom.hangUpFill.accent, WaveKind.STAY, at)
                    actions.hangUp(call.id)
                }
            }
            if (oneHandedMode == OneHandedMode.START) hangUp() else mute()
            Round(AppIcons.Speaker, if (speaker) "Earpiece" else "Speaker", null, on = speaker, modifier = wide) { at ->
                haptics.toggle(!speaker)
                onWave(accent, WaveKind.RIPPLE, at)
                val target = if (speaker) AudioRoute.Kind.EARPIECE else AudioRoute.Kind.SPEAKER
                state.routes.firstOrNull { it.kind == target }?.let(actions::route)
            }
            if (oneHandedMode == OneHandedMode.START) mute() else hangUp()
        }
    }
}

/**
 * A button of the island: filled with a custom colour's accent under its onAccent ([roles], CustomColors.kt), or
 * glass that takes the accent when on; round, or a capsule when [modifier] gives it a width.
 */
@Composable
private fun Round(
    icon: ImageVector,
    label: String,
    roles: ColorRoles?,
    size: Dp = 54.dp,
    on: Boolean = false,
    modifier: Modifier = Modifier.size(size),
    onClick: (at: Offset) -> Unit
) {
    // Its colour on the expressive scheme's default effects spec, its icon's cross fade on the effects spec; no swell of
    // its own past its size (requests.md point 172): the colour and the wave answer the tap.
    val motionScheme = MaterialTheme.motionScheme
    val fill by androidx.compose.animation.animateColorAsState(
        roles?.accent ?: if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        motionScheme.defaultEffectsSpec(),
        label = "fill"
    )
    val tint = when {
        roles != null -> roles.onAccent
        on -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    // Tapped, it lets its wave go from its centre.
    var center by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
            .clip(CircleShape)
            .background(fill)
            .clickable(onClickLabel = label) {
                onClick(center)
            },
        contentAlignment = Alignment.Center
    ) {
        // The icon turns into its other self when the button switches.
        androidx.compose.animation.Crossfade(icon, animationSpec = motionScheme.defaultEffectsSpec(), label = "icon") {
            Icon(it, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        }
    }
}

/** The call is on 2G: said in red next to the time, a warning sign before it. */
@Composable
private fun TwoG() {
    val red = MaterialTheme.colorScheme.error
    Spacer(Modifier.width(6.dp))
    Icon(AppIcons.Warning, contentDescription = "On 2G, can be listened to", tint = red, modifier = Modifier.size(13.dp))
    Spacer(Modifier.width(2.dp))
    Text("2G", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = red)
}

/** How a button's wave behaves once it has spread. */
private enum class WaveKind { SETTLE, STAY, RIPPLE }

private class IslandWave(val glass: GlassWave, val kind: WaveKind)

/**
 * The voice's waves: a few rounded bars, each lit from the call's green
 * at its foot to a light yellow at its top, rising and falling on its own
 * beat so the whole sways like speech (Android gives no app a phone
 * call's sound, so they move with the call, not with the words); low and
 * still while the call waits.
 */
@Composable
private fun Waves(live: Boolean) {
    // A loop, kept on its own linear clock: the scheme's specs are finite springs, the voice goes on while the call does.
    val t by rememberInfiniteTransition(label = "waves").animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = androidx.compose.animation.core.LinearEasing)), label = "t")
    // Calming down or waking up is an effect: the expressive scheme's default effects spec.
    val calm by animateFloatAsState(if (live) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "calm")
    // The light yellow and the call's green as the theme's custom colours (CustomColors.kt), tints on the glass.
    val custom = customColors()
    Canvas(Modifier.width(52.dp).height(22.dp)) {
        val bar = 3.dp.toPx()
        val gap = (size.width - Beats.size * bar) / (Beats.size - 1)
        val low = 4.dp.toPx()
        val brush = Brush.verticalGradient(listOf(custom.voice.accent, custom.answer.accent), startY = 0f, endY = size.height)
        Beats.forEachIndexed { i, (delayS, periodS) ->
            // Eased up and down, like the first preview's bars.
            val phase = ((t + delayS) / periodS) % 1f
            val ease = 0.5f - 0.5f * cos(phase * 2f * PI.toFloat())
            val h = low + (size.height - low) * ease * calm
            drawRoundRect(brush, Offset(i * (bar + gap), (size.height - h) / 2), Size(bar, h), CornerRadius(bar / 2))
        }
    }
}

/** Each bar's offset and beat, in seconds. */
private val Beats = listOf(0f to 0.9f, 0.12f to 0.96f, 0.3f to 0.88f, 0.05f to 1.02f, 0.22f to 0.92f, 0.4f to 0.98f, 0.16f to 0.9f, 0.34f to 1f)

/**
 * The call's clock as the call screen's bottom row, ContactGridManager#updateBottomRow: while the call is active its
 * timer from the connect time (elapsed, the Chronometer's DateUtils.formatElapsedTime: hours past the hour), none
 * before the connection; "Calling" before it is taken, "Connecting" once answered, "On hold" while held.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java#updateBottomRow
 * not ported: updateBottomRow's label, icons and forwarded number (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#updateBottomRow)
 * not ported: setBase, elapsedRealtime, isTimerStarted, LogUtil (platform: Compose recomposes the timer text)
 */
@Composable
private fun clockOf(call: CallInfo): String? {
    return when (call.phase) {
        CallPhase.ACTIVE -> if (call.connectedAt > 0) elapsed(call.connectedAt) else null
        CallPhase.HOLDING -> "On hold"
        CallPhase.ENDED -> "Ended"
        else -> if (call.connecting) "Connecting" else "Calling"
    }
}

/** The island folded while a call goes on (its small shape): its [width], its [height], and its [top] below the window's. */
class IslandSmall(val width: Dp, val height: Dp, val top: Dp)

/**
 * The island's small size and place, one answer for CallIsland's small shape, TabFrame's top row (the name's place keeps
 * this height) and the call screen's Back (CallActivity folds onto these bounds). Two thirds of the [room] it is given,
 * up to 300 dp, never under 240 dp where the room has it; 60 dp tall at least, grown by the line heights of what it holds
 * in the current scale (the 200 % font), as heightIn(min) would; its top under the status bar and the top row's own 8 dp
 * (FloatingTop's vertical padding: the island, taller than the row's 48 dp actions, sets the row's height).
 * Taken out of CallIsland's own sizes (lineOf, smallHeight, sizeOf's Shape.SMALL):
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/call/CallIsland.kt#L175-L191
 * and FloatingTop's row (heightIn(min = TopActionSize + 16.dp), padding(horizontal = PageGutter, vertical = 8.dp)):
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingTop
 * not ported: sizeOf (stays in CallIsland for its three shapes; its Shape.SMALL reads this), FloatingTop (the kit's row, read for its padding)
 */
@Composable
fun islandSmall(room: Dp): IslandSmall {
    val typo = MaterialTheme.typography
    val scaled = androidx.compose.ui.platform.LocalDensity.current
    fun lineOf(style: androidx.compose.ui.text.TextStyle) = with(scaled) { style.lineHeight.toDp() }
    val smallHeight = maxOf(60.dp, lineOf(typo.titleSmall) + lineOf(typo.labelLarge) + 16.dp)
    val top = with(scaled) { WindowInsets.statusBars.getTop(scaled).toDp() } + 8.dp
    return IslandSmall(min(room * 0.66f, 300.dp).coerceAtLeast(min(room, SmallDesignWidth)), smallHeight, top)
}

// The small shape's design width: islandSmall never goes under it where the room has it, and Small keeps its waves
// from it on.
private val SmallDesignWidth = 240.dp

/** The small shape's waves, by their test tag. */
internal const val WavesTag = "islandWaves"

/**
 * The tabs' top bar as Material's centred bar lays its title (TopAppBarMeasurePolicy's measure and placeTopAppBar), one
 * arithmetic for TabFrame's island Layout and the call screen's fold (tabsIslandRoom), in pixels. The bar is FloatingTop's
 * row inside its gutters: the centre slot and, on each side, an action's slot and the 12 dp gap (slotSide). The tabs
 * have no navigation icon (navigationIconWidth 0, its empty slot free room); the actions take their slot, the
 * magnifier's room and the gap. Left-handed the actions stand at the start (FloatingTop lays its trailing slot there),
 * so start and end swap. maxTitleWidth: the bar less both sides; placeTopAppBar: the title centred in the whole bar,
 * then moved off the side it would overlap, in the bar's own coordinates.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt#TopAppBarLayout
 * not ported: TopAppBarLayout's navigationIcon and actionIcons boxes, title colours, titleAlpha, subtitle,
 * hideTitleSemantics (platform: FloatingTop draws the actions), titleBaseline, titleVerticalArrangement,
 * titleBottomPadding, scrolledOffset (platform: the island hangs from the row's top), TopAppBarTitleInset (platform: the
 * gutter is outside the bar), the intrinsic measurements (platform: no intrinsic caller here)
 */
class TopAppBarMeasurePolicy(maxWidth: Int, actionsRoom: Dp, leftHanded: Boolean, density: Density) {
    val slotSide = with(density) { (TopActionSize + TitleGap).roundToPx() }
    val barWidth = maxWidth + slotSide * 2
    val navigationIconWidth = 0
    val actionIconsWidth = with(density) { (TopActionSize + actionsRoom + TitleGap).roundToPx() }
    val start = if (leftHanded) actionIconsWidth else navigationIconWidth
    val end = if (leftHanded) navigationIconWidth else actionIconsWidth
    val maxTitleWidth = (barWidth - start - end).coerceAtLeast(0)

    fun placeTopAppBar(titleWidth: Int): Int {
        // Align using the maxWidth, then reposition the title based on the start and the end.
        var titleX = Alignment.CenterHorizontally.align(titleWidth, barWidth, LayoutDirection.Ltr)
        if (titleX < start) {
            titleX += (start - titleX)
        } else if (titleX + titleWidth > barWidth - end) {
            titleX += ((barWidth - end) - (titleX + titleWidth))
        }
        return titleX
    }
}

/**
 * Where the main screen's top row holds the island in a window [window] wide: the room it gives it (first, the bar's
 * maxTitleWidth) and how far the island's middle sits from the window's left (second: its left as placeTopAppBar puts it
 * plus half its own width, islandSmall's). From MainTabs: beside the side dock the tabs keep its clearance at their
 * start unless the margins around the readable column hold the dock; ReadableScroll keeps them to a column of
 * ReadableWidth at most, centred; FloatingTop takes its gutters, then the bar (TopAppBarMeasurePolicy) with the
 * magnifier's room as TabFrame gives it and the actions at the start when [leftHanded].
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#L533-L545
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/navigation/WindowWidth.kt#L62-L76
 * not ported: ReadableScroll (its inset on each side read here as the column's width, min(tabs, ReadableWidth))
 */
@Composable
fun tabsIslandRoom(window: Dp, leftHanded: Boolean, magnifier: Boolean = true): Pair<Dp, Dp> {
    val side = com.yaz.dialer.navigation.WidthClass.of(window).usesSideDock
    val clearsPill = window - com.yaz.dialer.navigation.ReadableWidth >= com.yaz.dialer.ui.component.SideDockClearance * 2
    val start = if (side && !clearsPill) com.yaz.dialer.ui.component.SideDockClearance else 0.dp
    val tabs = window - start
    val column = min(tabs, com.yaz.dialer.navigation.ReadableWidth)
    val density = androidx.compose.ui.platform.LocalDensity.current
    with(density) {
        val slotSide = (TopActionSize + TitleGap).roundToPx()
        val slotWidth = ((column - com.yaz.dialer.ui.component.PageGutter * 2).roundToPx() - slotSide * 2).coerceAtLeast(0)
        // TabFrame's actionsRoom, from the same constants: the magnifier's round action and the gap beside Settings.
        val actionsRoom = if (magnifier) TopActionSize + ActionsSpacing else 0.dp
        val bar = TopAppBarMeasurePolicy(slotWidth, actionsRoom, leftHanded, density)
        val room = bar.maxTitleWidth.toDp()
        val titleWidth = islandSmall(room).width.roundToPx()
        val titleX = bar.placeTopAppBar(titleWidth)
        val barLeft = start + (tabs - column) / 2 + com.yaz.dialer.ui.component.PageGutter
        val middle = (barLeft.toPx() + titleX + titleWidth / 2f).toDp()
        // Right to left, TabFrame and the tabs place every piece relative to the start (placeRelative, the dock's
        // clearance at the start): the whole row mirrors, so the middle is read from the window's right.
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
        return room to (if (rtl) window - middle else middle)
    }
}

/** The island's place in its window, the view drawing it. */
class IslandSpot(val view: android.view.View, val bounds: androidx.compose.ui.geometry.Rect)

/** Back to the call's screen; from the island, the screen grows out of it (Android's clip reveal). */
fun openCallScreen(context: Context, from: IslandSpot? = null) {
    val options = from?.takeIf { it.bounds.width > 0f }?.let {
        android.app.ActivityOptions.makeClipRevealAnimation(it.view, it.bounds.left.toInt(), it.bounds.top.toInt(), it.bounds.width.toInt(), it.bounds.height.toInt()).toBundle()
    }
    // The intent says where the screen comes from, as the model's getIntent puts its extras: from the island, so Back
    // folds the screen back into it (point 154).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#getIntent
    // not ported: SHOW_DIALPAD, NEW_OUTGOING_CALL, FOR_FULL_SCREEN, FLAG_ACTIVITY_NO_USER_ACTION, ACTION_MAIN (platform: the island asks nothing more)
    val intent = Intent(context, CallActivity::class.java)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    intent.putExtra(CallActivity.FROM_ISLAND, from != null)
    context.startActivity(intent, options)
}
