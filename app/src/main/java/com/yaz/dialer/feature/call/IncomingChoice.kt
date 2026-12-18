package com.yaz.dialer.feature.call

import com.yaz.dialer.ui.component.GlassWave
import com.yaz.dialer.ui.component.SIGN_CONTRAST
import com.yaz.dialer.ui.component.readableOver
import com.yaz.dialer.ui.component.washedGround
import com.yaz.dialer.ui.component.drawGlassWave

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.customColors
import kotlin.math.hypot
import kotlinx.coroutines.launch

/**
 * Answer or decline an incoming call: two deep panes of glass, tapped like
 * any button, so nothing has to be learnt.
 *
 * While the phone rings, Answer breathes. Tapped, a button swells and lets a
 * wave of its colour go, which the call screen spreads over the whole window
 * (see [GlassWave] and [drawGlassWave]); the other button melts away. The
 * swell, its return and the melt are DialerTheme's expressive scheme (fast
 * spatial, default spatial, fast effects).
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncomingChoice(
    onAnswer: (answerVideoAsAudio: Boolean) -> Unit,
    onDecline: () -> Unit,
    onWave: (GlassWave) -> Unit,
    onMessage: (() -> Unit)? = null,
    onSilence: (() -> Unit)? = null,
    silenced: Boolean = false,
    onEndAndAnswer: (() -> Unit)? = null,
    isVideoCall: Boolean = false
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // Answer green and hang up red, the colours every phone uses, as the theme's custom colours (CustomColors.kt).
    val custom = customColors()
    val answerSwell = remember { Animatable(1f) }
    val declineSwell = remember { Animatable(1f) }
    val answerFade = remember { Animatable(1f) }
    val declineFade = remember { Animatable(1f) }
    // AnswerFragment's buttonAcceptClicked and buttonRejectClicked, false when the screen is made (its onCreateView).
    var buttonAcceptClicked by remember { mutableStateOf(false) }
    var buttonRejectClicked by remember { mutableStateOf(false) }
    var answerAt by remember { mutableStateOf(Offset.Zero) }
    var declineAt by remember { mutableStateOf(Offset.Zero) }

    // A loop, kept on its own clock: the scheme's specs are finite springs, the breath lasts as long as the ringing.
    val ringing = rememberInfiniteTransition(label = "ringing")
    val breath by ringing.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val motionScheme = MaterialTheme.motionScheme

    // The motion that goes beside the choice, never before it: the chosen button swells and lets its wave go, the
    // other one melts away. The call is answered or rejected in the tap itself (acceptCallByUser, rejectCall below).
    fun choose(answer: Boolean) {
        haptics.done()
        onWave(GlassWave(if (answer) custom.answerFill.accent else custom.hangUpFill.accent, if (answer) answerAt else declineAt))
        scope.launch {
            // The other one melts away while the chosen one swells.
            val other = if (answer) declineFade else answerFade
            launch { other.animateTo(0f, motionScheme.fastEffectsSpec()) }
            val swell = if (answer) answerSwell else declineSwell
            swell.animateTo(1.16f, motionScheme.fastSpatialSpec())
            swell.animateTo(1f, motionScheme.defaultSpatialSpec())
        }
    }

    // LineageOS InCallUI's AnswerFragment#acceptCallByUser (Apache-2.0): the call accepted once, in the tap, as audio or
    // as it was offered: answerScreenDelegate.onAnswer(answerVideoAsAudio) is this screen's onAnswer, then
    // buttonAcceptClicked; the swell plays beside it (choose).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#acceptCallByUser
    // not ported: LogUtil (platform: the app logs nothing of a call)
    fun acceptCallByUser(answerVideoAsAudio: Boolean) {
        if (!buttonAcceptClicked) {
            onAnswer(answerVideoAsAudio)
            buttonAcceptClicked = true
            choose(answer = true)
        }
    }

    // AnswerFragment#rejectCall: the call rejected once, in the tap (answerScreenDelegate.onReject is onDecline).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#rejectCall
    // not ported: getContext, LogUtil (platform: the app logs nothing of a call)
    fun rejectCall() {
        if (!buttonRejectClicked) {
            buttonRejectClicked = true
            onDecline()
            choose(answer = false)
        }
    }

    // AnswerFragment#performAnswerAndRelease: its button leaves (restoreAnswerAndReleaseButtonAnimation, here the row's
    // melt in choose), answerScreenDelegate.onAnswerAndReleaseCall is onEndAndAnswer, then buttonAcceptClicked; guarded
    // by buttonAcceptClicked as acceptCallByUser, so a second tap calls nothing.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#performAnswerAndRelease
    // not ported: affordanceHolderLayout.reset, secondaryButton.animate (platform: no swipe affordance layout here)
    fun performAnswerAndRelease(onAnswerAndReleaseCall: () -> Unit) {
        if (!buttonAcceptClicked) {
            choose(answer = true)
            onAnswerAndReleaseCall()
            buttonAcceptClicked = true
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    // Quieter choices above: write back instead, or just stop the ringing
    // and let the call go to voicemail by itself. Centred, a control goes under the others when they do not fit (the
    // 200 % font with a video call's Audio only), as the call screen's status row and the dialpad's pills:
    // https://developer.android.com/develop/ui/compose/layouts/flow
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(ControlGap, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp).graphicsLayer {
            val f = minOf(answerFade.value, declineFade.value)
            alpha = f
        }
    ) {
        // Each control drawn at the grid's sizes, read from the same values: incall_labeled_button_size (64 dp, 48 on
        // a small window) and incall_labeled_button_icon_size (36 dp).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/res/values/dimens.xml#incall_labeled_button_size
        // not ported: the other dimens (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#incallLabeledButtonSize)
        val incallLabeledButtonSize = incallLabeledButtonSize()
        if (onMessage != null) {
            CallControl(AppIcons.Message, "Message", on = false, order = 0, diameter = incallLabeledButtonSize, imageSize = IncallLabeledButtonIconSize, onClick = onMessage)
        }
        if (isVideoCall) {
            // A ringing video call answered as audio: LineageOS InCallUI's ANSWER_VIDEO_AS_AUDIO (Apache-2.0), the
            // secondary behaviour its initSecondaryButton gives a video call: its icon quantum_ic_videocam_off, its
            // content description and accessibility label the control's words, its performAction acceptCallByUser(true).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#ANSWER_VIDEO_AS_AUDIO
            // not ported: hintText (the swipe hint of its answer method; these controls are tapped)
            CallControl(AppIcons.VideocamOff, "Audio only", on = false, order = 1, diameter = incallLabeledButtonSize, imageSize = IncallLabeledButtonIconSize, onClick = { acceptCallByUser(true /* answerVideoAsAudio */) })
        }
        if (onEndAndAnswer != null) {
            // With a call going on, Answer holds it; this ends it instead.
            // ANSWER_AND_RELEASE's performAction.
            CallControl(AppIcons.CallEnd, "End & answer", on = false, order = 2, diameter = incallLabeledButtonSize, imageSize = IncallLabeledButtonIconSize, onClick = { performAnswerAndRelease(onEndAndAnswer) })
        }
        if (onSilence != null) {
            // Silence as the call's checkable buttons, CheckableLabeledButton#setChecked: one icon and one label in both
            // states, checked once the ringer is silenced (the checked wash, at full strength), its description saying
            // the state. A tap asking the state it already has does nothing (userRequestedSetChecked's isChecked test):
            // silenced, it takes no more taps.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/incall/impl/CheckableLabeledButton.java#setChecked
            // not ported: performSetChecked, refreshDrawableState (in app/src/main/java/com/yaz/dialer/feature/call/CallControls.kt#CallControl)
            CallControl(
                AppIcons.NotificationsOff,
                "Silence",
                on = silenced,
                order = 1,
                diameter = incallLabeledButtonSize,
                imageSize = IncallLabeledButtonIconSize,
                contentDescription = if (silenced) "Silenced" else "Silence",
                onClick = { if (!silenced) onSilence() }
            )
        }
    }
    Spacer(Modifier.height(36.dp))
    // FlorisBoard's ImeUi row: the one-handed side read from the settings, the element put before the others for
    // START and after them for END, each keeping its own layout. Here Answer is that element: at the end for a right
    // hand (Decline first, as every phone), first for a left hand (Settings' Left-handed). The wave starts from each
    // button's centre as measured (onCenter), so it follows the button to its side.
    // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
    // not ported: OneHandedPanel (the empty side's panel with its arrows: here the row's other button stands there),
    // oneHandedModeScaleFactor and keyboardWeight (the keyboard narrowed to the thumb: the buttons keep their size),
    // the portrait-only test (a call is answered in either orientation), the Ltr provided around the row
    // (LocalLayoutDirection is never provided anew in Dialer), SnyggBox, SnyggSurfaceView, bottomOffset, the IME modes
    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
    // The two targets mirrored whatever their words, as AnswerFragment#onCreateView lays its answer method: two columns
    // of one width, each circle centred in its own and its label wrapping under it, so the circles stand at equal
    // distances from the row's centre ("Hold & answer" included).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#onCreateView
    // not ported: the rest of onCreateView (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        @Composable
        fun AnswerButton() = GlassCallButton(
            icon = AppIcons.Call,
            label = if (onEndAndAnswer != null) "Hold & answer" else "Answer",
            color = custom.answerFill.accent,
            contentColor = custom.answerFill.onAccent,
            size = 88.dp,
            swell = answerSwell.value * (1f + 0.04f * breath),
            fade = answerFade.value,
            onCenter = { answerAt = it },
            // Gone with its melt once the call is rejected: the model's answer method takes one choice.
            enabled = !buttonRejectClicked,
            onClick = { acceptCallByUser(false /* answerVideoAsAudio */) }
        )
        if (oneHandedMode == OneHandedMode.START) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { AnswerButton() }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
            GlassCallButton(
                icon = AppIcons.CallEnd,
                label = "Decline",
                color = custom.hangUpFill.accent,
                contentColor = custom.hangUpFill.onAccent,
                size = 88.dp,
                swell = declineSwell.value,
                fade = declineFade.value,
                onCenter = { declineAt = it },
                enabled = !buttonAcceptClicked,
                onClick = { rejectCall() }
            )
        }
        if (oneHandedMode == OneHandedMode.END) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { AnswerButton() }
        }
    }
    }
}

/**
 * A call button in deep glass: a pane tinted in [color] with a strong lens, its icon in [contentColor] (a custom
 * colour's accent and onAccent, CustomColors.kt),
 * [swell] for the scale and [fade] for melting away; no halo, ring nor rim
 * around it, the glass lives inside its shape. It sinks a little under the
 * finger (the expressive scheme's fast spatial spring), and reports its
 * centre in the window to [onCenter].
 * https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 */
@Composable
fun GlassCallButton(
    icon: ImageVector,
    label: String,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp,
    swell: Float = 1f,
    fade: Float = 1f,
    onCenter: ((Offset) -> Unit)? = null,
    labelShown: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val glass = LocalGlass.current
    val tinted = rememberTinted(glass, color.copy(alpha = 0.66f))
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val sink by animateFloatAsState(if (pressed) 0.92f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.graphicsLayer {
            alpha = fade
            val melt = 0.6f + 0.4f * fade
            scaleX = melt
            scaleY = melt
        }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = swell * sink
                    scaleY = swell * sink
                }
                .then(if (onCenter != null) Modifier.onGloballyPositioned { onCenter(it.boundsInRoot().center) } else Modifier)
        ) {
            val base = Modifier.size(size).clip(CircleShape)
            Box(
                contentAlignment = Alignment.Center,
                modifier = (if (tinted != null) base.glassZone(CircleShape, tinted, lens = 1.6f) else base.background(color))
                    .clickable(interactionSource = press, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            ) {
                // On the glass, by its ratio against the colour at 0.66 over the ground (readableOver, point 169).
                val sign = if (tinted != null) {
                    readableOver(washedGround(tinted.ground, tinted.zoneTint), contentColor, MaterialTheme.colorScheme.onSurface, SIGN_CONTRAST, MaterialTheme.colorScheme.surface, keep = SIGN_CONTRAST)
                } else {
                    contentColor
                }
                Icon(icon, contentDescription = label, tint = sign, modifier = Modifier.size(size * 0.4f))
            }
        }
        if (labelShown) {
            Spacer(Modifier.height(8.dp))
            // Centred under the circle, wrapping within its column.
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** The same glass as [look], tinted with [tint] instead of the zone's own fill. */
@Composable
internal fun rememberTinted(look: GlassLook?, tint: Color?): GlassLook? = remember(look, tint) {
    if (look == null || tint == null) {
        null
    } else {
        // Quiet stays quiet: the tint is the one flat fill (Modules' GlassZone and GlassBackdrop, look.quiet).
        GlassLook(look.dark, look.ground, look.halos, zoneTint = tint, floatTint = tint, accentTint = look.accentTint, quiet = look.quiet)
    }
}
