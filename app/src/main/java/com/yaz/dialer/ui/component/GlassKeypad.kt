package com.yaz.dialer.ui.component

import androidx.compose.foundation.background
import android.content.res.Configuration
import android.text.TextUtils
import android.util.Log
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.hypot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.zone
import kotlinx.coroutines.withTimeoutOrNull

private val KeyDigitStyle = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Normal, lineHeight = 32.sp)

/** The letters under each key, as on every phone. */
private val KeyLetters = mapOf(
    '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO",
    '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '0' to "+"
)

/**
 * The twelve keys of a phone, each its own pane of glass with its letters.
 *
 * [onPress] when a key goes down (a tone starts), [onRelease] when the last
 * key held comes up (PressedDialpadKeys). Held past the long press delay,
 * [onLongPress] is offered the key: it returns true when it used it (0 gives
 * +), and the tone stops there unless another key is held.
 * [voicemail] marks the 1 key with the voicemail sign, as on the dialpad
 * (not during a call, where 1 is only a tone).
 * [colors], when given, makes every key one same container in its containerColor and contentColor, no glass per
 * key: the call screen's keypad passes Material's filled tonal icon button colours (requests.md point 90).
 * [maxSide], the room a key is given, as dialpad.xml's rows of weight 1 and keys of weight 15 fill the dialpad: a key
 * takes the smaller of its natural side (keypadKeySide) and that room, never under Material's 48 dp touch target; the
 * gaps between the keys and the key's digit and letters shrink in the same ratio (keyFill), the letters left out when
 * they would fall under 14 sp (GlassKey).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad.xml#dialpad
 * not ported: DialpadSpaceStyle's side spaces (platform: the keys stay centred in their column), end_call_space (in
 * app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#DialpadKeys)
 */
@Composable
fun GlassKeypad(
    onPress: (Char) -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    keySize: Dp = 72.dp,
    onLongPress: (Char) -> Boolean = { false },
    voicemail: Boolean = false,
    lit: Char? = null,
    colors: IconButtonColors? = null,
    maxSide: Dp = Dp.Infinity
) {
    // The keys held, kept across compositions; the callers' lambdas refreshed at each one.
    val keys = remember { PressedDialpadKeys() }
    keys.onPress = onPress
    keys.stopTone = onRelease
    keys.onLongPress = onLongPress
    // Cleared as the screen resumes and pauses, as the model's onResume and onPause clear pressedDialpadKeys.
    LifecycleResumeEffect(keys) {
        keys.pressedDialpadKeys.clear()
        onPauseOrDispose { keys.pressedDialpadKeys.clear() }
    }
    val natural = keypadKeySide(keySize)
    val side = minOf(natural, maxSide).coerceAtLeast(48.dp)
    val keyFill = side / natural
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp * keyFill)) {
        listOf("123", "456", "789", "*0#").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp * keyFill)) {
                row.forEach { key -> GlassKey(key, side, keys, keys::onLongClick, voicemail && key == '1', lit = lit == key, colors = colors, keyFill = keyFill) }
            }
        }
    }
}

/**
 * DialpadKeyButton's OnPressedListener: told of a key's press and of its release.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadKeyButton.java#OnPressedListener
 */
internal fun interface OnPressedListener {

    fun onPressed(view: Char, pressed: Boolean)
}

/**
 * The keys held, LineageOS's DialpadFragment#onPressed: a key gone down is typed (onPress) and added to
 * pressedDialpadKeys; a key gone up is removed, and the tone stops (stopTone, the caller's onRelease) only when none is
 * left held, so a second finger never cuts the first one's tone. onLongClick for a key it used (0 held gives +): the
 * tone stopped and the key removed, as the model's R.id.zero branch does, here only once no other key is held.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onPressed
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
 * not ported: keyPressed (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#keyPressed), the
 * R.id branches of onLongClick (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#onLongClick)
 */
private class PressedDialpadKeys : OnPressedListener {
    val pressedDialpadKeys = HashSet<Char>(12)
    var onPress: (Char) -> Unit = {}
    var stopTone: () -> Unit = {}
    var onLongPress: (Char) -> Boolean = { false }

    override fun onPressed(view: Char, pressed: Boolean) {
        if (pressed) {
            onPress(view)
            pressedDialpadKeys.add(view)
        } else {
            if (pressedDialpadKeys.remove(view) && pressedDialpadKeys.isEmpty()) {
                stopTone()
            }
        }
    }

    fun onLongClick(view: Char): Boolean {
        if (!onLongPress(view)) return false
        if (pressedDialpadKeys.remove(view) && pressedDialpadKeys.isEmpty()) {
            stopTone()
        }
        return true
    }
}

// DialpadView's TAG and animation parameters, and dimens.xml's dialpad_key_button_translate_y.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#L56-L61
private const val TAG = "DialpadView"
private const val DELAY_MULTIPLIER = 0.66
private const val DURATION_MULTIPLIER = 0.8
private const val KEY_FRAME_DURATION = 33
private val translateDistance = 100.dp

// AnimUtils' interpolator.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/animation/AnimUtils.java#L33
private val EASE_OUT_EASE_IN = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/**
 * The key's animation delay, for landscape left to right, landscape right to left, or portrait.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#getKeyButtonAnimationDelay
 */
private fun getKeyButtonAnimationDelay(buttonId: Char, isLandscapeMode: Boolean, isRtl: Boolean): Int {
    if (isLandscapeMode) {
        if (isRtl) {
            if (buttonId == '3') {
                return KEY_FRAME_DURATION * 1
            } else if (buttonId == '6') {
                return KEY_FRAME_DURATION * 2
            } else if (buttonId == '9') {
                return KEY_FRAME_DURATION * 3
            } else if (buttonId == '#') {
                return KEY_FRAME_DURATION * 4
            } else if (buttonId == '2') {
                return KEY_FRAME_DURATION * 5
            } else if (buttonId == '5') {
                return KEY_FRAME_DURATION * 6
            } else if (buttonId == '8') {
                return KEY_FRAME_DURATION * 7
            } else if (buttonId == '0') {
                return KEY_FRAME_DURATION * 8
            } else if (buttonId == '1') {
                return KEY_FRAME_DURATION * 9
            } else if (buttonId == '4') {
                return KEY_FRAME_DURATION * 10
            } else if (buttonId == '7' || buttonId == '*') {
                return KEY_FRAME_DURATION * 11
            }
        } else {
            if (buttonId == '1') {
                return KEY_FRAME_DURATION * 1
            } else if (buttonId == '4') {
                return KEY_FRAME_DURATION * 2
            } else if (buttonId == '7') {
                return KEY_FRAME_DURATION * 3
            } else if (buttonId == '*') {
                return KEY_FRAME_DURATION * 4
            } else if (buttonId == '2') {
                return KEY_FRAME_DURATION * 5
            } else if (buttonId == '5') {
                return KEY_FRAME_DURATION * 6
            } else if (buttonId == '8') {
                return KEY_FRAME_DURATION * 7
            } else if (buttonId == '0') {
                return KEY_FRAME_DURATION * 8
            } else if (buttonId == '3') {
                return KEY_FRAME_DURATION * 9
            } else if (buttonId == '6') {
                return KEY_FRAME_DURATION * 10
            } else if (buttonId == '9' || buttonId == '#') {
                return KEY_FRAME_DURATION * 11
            }
        }
    } else {
        if (buttonId == '1') {
            return KEY_FRAME_DURATION * 1
        } else if (buttonId == '2') {
            return KEY_FRAME_DURATION * 2
        } else if (buttonId == '3') {
            return KEY_FRAME_DURATION * 3
        } else if (buttonId == '4') {
            return KEY_FRAME_DURATION * 4
        } else if (buttonId == '5') {
            return KEY_FRAME_DURATION * 5
        } else if (buttonId == '6') {
            return KEY_FRAME_DURATION * 6
        } else if (buttonId == '7') {
            return KEY_FRAME_DURATION * 7
        } else if (buttonId == '8') {
            return KEY_FRAME_DURATION * 8
        } else if (buttonId == '9') {
            return KEY_FRAME_DURATION * 9
        } else if (buttonId == '*') {
            return KEY_FRAME_DURATION * 10
        } else if (buttonId == '0' || buttonId == '#') {
            return KEY_FRAME_DURATION * 11
        }
    }
    Log.e(TAG, "Attempted to get animation delay for invalid key button id.")
    return 0
}

/**
 * The key's animation duration, for landscape left to right, landscape right to left, or portrait.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#getKeyButtonAnimationDuration
 */
private fun getKeyButtonAnimationDuration(buttonId: Char, isLandscapeMode: Boolean, isRtl: Boolean): Int {
    if (isLandscapeMode) {
        if (isRtl) {
            if (buttonId == '1' || buttonId == '4' || buttonId == '7' || buttonId == '*') {
                return KEY_FRAME_DURATION * 8
            } else if (buttonId == '2' || buttonId == '5' || buttonId == '8' || buttonId == '0') {
                return KEY_FRAME_DURATION * 9
            } else if (buttonId == '3' || buttonId == '6' || buttonId == '9' || buttonId == '#') {
                return KEY_FRAME_DURATION * 10
            }
        } else {
            if (buttonId == '1' || buttonId == '4' || buttonId == '7' || buttonId == '*') {
                return KEY_FRAME_DURATION * 10
            } else if (buttonId == '2' || buttonId == '5' || buttonId == '8' || buttonId == '0') {
                return KEY_FRAME_DURATION * 9
            } else if (buttonId == '3' || buttonId == '6' || buttonId == '9' || buttonId == '#') {
                return KEY_FRAME_DURATION * 8
            }
        }
    } else {
        if (buttonId == '1' || buttonId == '2' || buttonId == '3' || buttonId == '4' || buttonId == '5' || buttonId == '6') {
            return KEY_FRAME_DURATION * 10
        } else if (buttonId == '7' || buttonId == '8' || buttonId == '9') {
            return KEY_FRAME_DURATION * 9
        } else if (buttonId == '*' || buttonId == '0' || buttonId == '#') {
            return KEY_FRAME_DURATION * 8
        }
    }
    Log.e(TAG, "Attempted to get animation duration for invalid key button id.")
    return 0
}

/**
 * The side of every key, which grows with the font: the content (digit, letters, voicemail sign)
 * must sit inside the circle, so the diameter is the diagonal of the largest content measured with
 * TextMeasurer (https://developer.android.com/develop/ui/compose/text/measure-text-layout) plus a
 * margin, never under [keySize]; every key takes the same one so the grid stays aligned, and the
 * dialpad's call row takes it too. AOSP Dialer's DialpadKeyButton keeps digit and letters inside
 * the key as well
 * (https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/dialpadview/DialpadKeyButton.java).
 */
@Composable
fun keypadKeySide(keySize: Dp = 72.dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val lettersStyle = MaterialTheme.typography.labelSmall
    return remember(keySize, lettersStyle, density) {
        val digit = measurer.measure("0", KeyDigitStyle, softWrap = false, maxLines = 1).size
        val letters = KeyLetters.values.map { measurer.measure(it, lettersStyle, softWrap = false, maxLines = 1).size }
        val width = maxOf(digit.width, letters.maxOf { it.width })
        val height = digit.height + maxOf(letters.maxOf { it.height }, with(density) { 16.dp.roundToPx() })
        val diagonal = with(density) { hypot(width.toDouble(), height.toDouble()).toFloat().toDp() }
        maxOf(keySize, diagonal + 8.dp)
    }
}

/**
 * One key, Material's FilledTonalIconButton's shapes overload: [interactionSource] (hoisted, else its own) carries the
 * press, the container's shape morphs from IconButtonDefaults.shapes()'s shape to the large icon button's pressed shape
 * (shapeForInteraction below), Material's ripple (LocalIndication) drawn from the same source. With [colors] (the call
 * screen's keypad) the container is filled with its colors' containerColor, its content in the colors' contentColor,
 * no glass sampled per key (requests.md point 90); without, the dialpad's glass as before.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#FilledTonalIconButton
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#SurfaceIconButton
 * not ported: Surface and its minimum touch target (platform: a key is 72 dp at least), the border (platform: null in the
 * source), enabled (platform: a key is never disabled)
 *
 * The press as LineageOS's DialpadKeyButton: setPressed draws the pressed state (the press interaction), then tells the
 * listener ([onPressed], GlassKeypad's PressedDialpadKeys); simulateClickForAccessibility, TalkBack's click, presses then
 * releases, unless the key is pressed already; the long click offered to TalkBack too.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadKeyButton.java#setPressed
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadKeyButton.java#simulateClickForAccessibility
 * not ported: onHoverEvent, onSizeChanged, performAccessibilityAction, onInitializeAccessibilityNodeInfo (platform:
 * Compose semantics give TalkBack its actions), sendAccessibilityEvent (platform: Compose sends the clicked event)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GlassKey(
    key: Char,
    size: Dp,
    onPressedListener: OnPressedListener?,
    onLongPress: (Char) -> Boolean,
    voicemail: Boolean,
    lit: Boolean = false,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    keyFill: Float = 1f
) {
    // Lit by a tune played on the keys: it swells and glows in the accent.
    // The swell is a scale: the theme's fast spatial spring (Suite U19).
    val motion = MaterialTheme.motionScheme
    val glow by androidx.compose.animation.core.animateFloatAsState(if (lit) 1f else 0f, motion.fastSpatialSpec(), label = "lit")
    val accent = MaterialTheme.colorScheme.primary
    // DialpadView's animateShow: each key slides in from the translate distance, after its own delay and over its own
    // duration, on EASE_OUT_EASE_IN; along X in landscape (negative in an RTL locale), along Y upright. It runs each
    // time the keypad comes to show, as DialpadFragment's onHiddenChanged calls it (the in-call dialpad's too).
    // [slide] is the share of the distance still to go.
    // not ported: showListener, AnimatorListenerAdapter (platform: the layer draws the translation from the first frame)
    val configuration = LocalConfiguration.current
    val isLandscapeMode = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isRtl = TextUtils.getLayoutDirectionFromLocale(configuration.locales[0]) == View.LAYOUT_DIRECTION_RTL
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#animateShow
    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        val delay = (getKeyButtonAnimationDelay(key, isLandscapeMode, isRtl) * DELAY_MULTIPLIER).toInt()
        val duration = (getKeyButtonAnimationDuration(key, isLandscapeMode, isRtl) * DURATION_MULTIPLIER).toInt()
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#animateShow
        slide.animateTo(0f, tween(durationMillis = duration, delayMillis = delay, easing = EASE_OUT_EASE_IN))
    }
    val haptics = rememberHaptics()
    val glass = LocalGlass.current
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    // The key is the view the listener is told about.
    val view = key

    // SurfaceIconButton's shapes overload: the hoisted interactionSource, else one of its own, and the shape for it.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#SurfaceIconButton
    @Suppress("NAME_SHADOWING")
    val interactionSource = interactionSource ?: remember { MutableInteractionSource() }
    // The round shape held, the press morphing to the large icon button's pressed shape (a 72 dp key is a large one):
    // the library's own largePressedShape, IconButtonLargeTokens.PressedContainerShape, passed through shapes().
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButtonDefaults.kt#largePressedShape
    val shape = shapeForInteraction(IconButtonDefaults.shapes(pressedShape = IconButtonDefaults.largePressedShape), interactionSource)
    // Clickable's pressInteraction: the press emitted on the down, released on the up; no delay (delayPressInteraction
    // is false: a key is never in a scrolling container).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#handlePressInteractionStart
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#handlePressInteractionRelease
    // not ported: delayJob, TapIndicationDelay (platform: no scrolling parent here), the indirect pointer's
    // indirectPointerPressInteraction (platform: touch and accessibility only)
    // The down's position kept for the press (the gesture below writes it), the ripple starting under the finger.
    val pressInteraction = remember { mutableStateOf<PressInteraction.Press?>(null) }
    val downPosition = remember { mutableStateOf(Offset.Zero) }
    fun handlePressInteractionStart(offset: Offset) {
        val press = PressInteraction.Press(offset)
        pressInteraction.value = press
        interactionSource.tryEmit(press)
    }
    fun handlePressInteractionRelease() {
        pressInteraction.value?.let {
            val interaction = PressInteraction.Release(it)
            interactionSource.tryEmit(interaction)
        }
        pressInteraction.value = null
    }
    // The view's own pressed state (View's setPressed and isPressed) drawn by Clickable's interactions above.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#handlePressInteractionStart
    fun handlePressInteraction(pressed: Boolean) {
        if (pressed) handlePressInteractionStart(downPosition.value) else handlePressInteractionRelease()
    }
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#pressInteraction
    fun isPressed(): Boolean = pressInteraction.value != null
    // DialpadKeyButton's setPressed: the pressed state drawn (super.setPressed), then the listener told.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadKeyButton.java#setPressed
    fun setPressed(pressed: Boolean) {
        handlePressInteraction(pressed)
        if (onPressedListener != null) {
            onPressedListener.onPressed(view, pressed)
        }
    }
    // DialpadKeyButton's simulateClickForAccessibility: when accessibility is on, simulate press and release to
    // preserve the semantic meaning of performClick().
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadKeyButton.java#simulateClickForAccessibility
    fun simulateClickForAccessibility() {
        // Checking the press state prevents double activation.
        if (isPressed()) {
            return
        }

        setPressed(true)

        setPressed(false)
    }
    val base = Modifier.size(size).clip(shape)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.graphicsLayer {
            val offset = slide.value * translateDistance.roundToPx()
            if (isLandscapeMode) {
                // Landscape orientation requires translation along the X axis.
                // For RTL locales, ensure we translate negative on the X axis.
                translationX = (if (isRtl) -1 else 1) * offset
            } else {
                // Portrait orientation requires translation along the Y axis.
                translationY = offset
            }
            val s = 1f + 0.1f * glow
            scaleX = s
            scaleY = s
        }.then(
            when {
                colors != null -> base.background(colors.containerColor, shape)
                glass != null -> base.glassZone(shape, glass, lens = 1f)
                else -> base.background(MaterialTheme.colorScheme.zone)
            }
        )
            // Material's ripple on the key's press (SurfaceIconButton's Surface draws LocalIndication on its source).
            .indication(interactionSource, LocalIndication.current)
            // TalkBack's click is simulateClickForAccessibility (performAccessibilityAction's ACTION_CLICK), its long
            // click the key's long press.
            .semantics {
                role = Role.Button
                contentDescription = key.toString()
                onClick {
                    simulateClickForAccessibility()
                    true
                }
                onLongClick { onLongPress(key) }
            }
            .pointerInput(key) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    haptics.tick()
                    downPosition.value = down.position
                    setPressed(true)
                    val up = withTimeoutOrNull(longPress) { waitForUpOrCancellation() }
                    if (up == null && onLongPress(key)) {
                        haptics.firm()
                        waitForUpOrCancellation()
                    } else if (up == null) {
                        waitForUpOrCancellation()
                    }
                    setPressed(false)
                }
            }
    ) {
        if (glow > 0.01f) androidx.compose.foundation.Canvas(Modifier.matchParentSize()) { drawCircle(accent.copy(alpha = 0.45f * glow)) }
        // The filled tonal button's content in its contentColor; the dialpad's keys keep the surface's. A key given
        // less room than its natural side (keyFill under 1, GlassKeypad's maxSide) draws its digit, letters and sign
        // in the same ratio, as the model's keys fill the room their row gives them (dialpad.xml); its letters are
        // left out once they would fall under the suite's 14 sp floor (ReadableMinSize): the digit alone still
        // types and calls, a letter under 14 sp would not be read.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad.xml#dialpad
        val lettersStyle = MaterialTheme.typography.labelSmall.let { it.copy(fontSize = it.fontSize * keyFill, lineHeight = it.lineHeight * keyFill) }
        val content: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(key.toString(), style = KeyDigitStyle.copy(fontSize = KeyDigitStyle.fontSize * keyFill, lineHeight = KeyDigitStyle.lineHeight * keyFill))
                KeyLetters[key]?.takeIf { lettersStyle.fontSize.value >= ReadableMinSize.value }?.let {
                    Text(it, style = lettersStyle, color = colors?.contentColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (voicemail) {
                    Icon(
                        AppIcons.Voicemail,
                        contentDescription = null,
                        tint = colors?.contentColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp * keyFill)
                    )
                }
            }
        }
        if (colors != null) {
            CompositionLocalProvider(LocalContentColor provides colors.contentColor, content = content)
        } else {
            content()
        }
    }
}

/**
 * The container's shape for the press, IconButton.kt's shapeForInteraction: the shapes' own when static, else the
 * pressed shape while pressed, morphing on the theme's default effects spec (MotionSchemeKeyTokens.DefaultEffects:
 * no bounce in this component).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#shapeForInteraction
 * not ported: the IconToggleButtonShapes overloads of shapeForInteraction and shapeByInteraction, and its isStatic and
 * isCornerBasedShape (platform: a key is never checked)
 */
@Composable
private fun shapeForInteraction(
    shapes: IconButtonShapes,
    interactionSource: MutableInteractionSource
): Shape {
    if (shapes.isStatic) {
        return shapes.shape
    }
    // The theme's default effects spec, as IconButton.kt reads MotionSchemeKeyTokens.DefaultEffects: no bounce in this
    // component.
    val defaultAnimationSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val pressed by interactionSource.collectIsPressedAsState()

    return shapeByInteraction(shapes, pressed, defaultAnimationSpec)
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#isCornerBasedShape
private val IconButtonShapes.isCornerBasedShape: Boolean
    get() = shape is CornerBasedShape && pressedShape is CornerBasedShape

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#isStatic
private val IconButtonShapes.isStatic: Boolean
    get() = shape === pressedShape

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt#shapeByInteraction
@Composable
private fun shapeByInteraction(
    shapes: IconButtonShapes,
    pressed: Boolean,
    animationSpec: FiniteAnimationSpec<Float>
): Shape {
    val shape =
        if (pressed) {
            shapes.pressedShape
        } else shapes.shape

    if (shapes.isCornerBasedShape) {
        return key(shapes) { rememberAnimatedShape(shape as CornerBasedShape, animationSpec) }
    }
    return shape
}

/**
 * A state class that manages the animation between different corner based shapes: the progress of the morph, the
 * start and the target shapes; it reverses smoothly when the target goes back to the start before the end.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#AnimatedShapeState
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

        val morphed = lerp(startShape, targetShape, currentProgress)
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
                    else -> lerp(capturedStart, capturedTarget, currentProgress)
                }

            targetShape = newTarget
            cachedMorphedShape = null
            progress.snapTo(0f)
            progress.animateTo(1f, spec)
        }
    }

    // Interpolatable.lerp of two corner based shapes (internal to compose ui): each corner resolved at the shape's size.
    private fun lerp(start: CornerBasedShape, stop: CornerBasedShape, fraction: Float): CornerBasedShape =
        RoundedCornerShape(
            topStart = lerp(start.topStart, stop.topStart, fraction),
            topEnd = lerp(start.topEnd, stop.topEnd, fraction),
            bottomEnd = lerp(start.bottomEnd, stop.bottomEnd, fraction),
            bottomStart = lerp(start.bottomStart, stop.bottomStart, fraction)
        )

    private fun lerp(start: CornerSize, stop: CornerSize, fraction: Float): CornerSize = object : CornerSize {
        override fun toPx(shapeSize: Size, density: Density): Float =
            androidx.compose.ui.util.lerp(start.toPx(shapeSize, density), stop.toPx(shapeSize, density), fraction)
    }
}

/**
 * Resolves and remembers a shape that smoothly morphs between corner based shapes.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#rememberAnimatedShape
 * not ported: offset and CenterOpticallyCoefficient (platform: ShapeWithHorizontalCenterOptically is internal to material3)
 */
@Composable
private fun rememberAnimatedShape(state: AnimatedShapeState): Shape {
    return remember(state) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                // Returns the cached shape or allocates a new one if progress advanced
                val morphedShape = state.getMorphedShape()

                // Delegate outline creation to the morphed shape
                return morphedShape.createOutline(size, layoutDirection, density)
            }
        }
    }
}

// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/AnimatedShape.kt#rememberAnimatedShape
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
