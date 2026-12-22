package com.yaz.dialer.feature.dialpad

import android.content.Context
import android.telephony.TelephonyManager
import android.telephony.emergency.EmergencyNumber
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.component.LABEL_CONTRAST
import com.yaz.dialer.ui.component.ReadableMinSize
import com.yaz.dialer.ui.component.readableOver
import com.yaz.dialer.ui.component.washedGround
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long SOS is held before it calls: long enough that a pocket never does it. */
private const val HOLD_SECONDS = 3

/**
 * The emergency call, next to Voicemail. A tap only says how it works;
 * held, it fills with red second by second, a buzz each second, and
 * calls when full. Letting go before cancels.
 *
 * Drawn as the kit's QuietButton draws Voicemail beside it, one look glass on and off: its shape (TextButton's
 * ButtonDefaults.textShape), its container (with glass, the quiet pane of the floating tint, GlassLook's zoneTint set to
 * its floatTint; without, the text button's own containerColor), its words in the error role at rest (the published
 * SosButton's colour, not the text button's contentColor), its padding (ContentPadding in glass, TextButtonContentPadding without) and its least size (ButtonDefaults.MinWidth
 * and MinHeight); its words labelLarge, TextButton's style, shrinking (TextAutoSize.StepBased) down to 14 sp so the
 * pill holds on its half of the row. Its 3 s hold, its fill, its lift and its haptics stay its own, held, the pill in
 * hang up red as before.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/BoldButtons.kt#QuietButton
 * not ported: QuietButton's click and its haptics.tick (platform: SOS calls on a 3 s hold, never on a click), its
 * enabled (platform: SOS is never disabled), GlassTarget (in
 * app/src/main/java/com/yaz/dialer/feature/dialpad/Sos.kt#SosButton: minimumInteractiveComponentSize below)
 */
@Composable
fun SosButton(onCall: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val number = remember { emergencyNumber(context) }
    val call by rememberUpdatedState(onCall)
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (hint) {
            delay(2000)
            hint = false
        }
    }
    val left = ceil(HOLD_SECONDS * (1f - fill.value)).toInt().coerceAtLeast(1)
    val label = when {
        holding -> "$number, $left"
        hint -> "Hold to call $number"
        else -> "SOS"
    }
    // Every label the pill can show, laid out together, the unseen ones transparent: the widest sets the pill's room
    // once, so it never changes width and the centred row around it never moves under the finger.
    val labels = remember(number) { listOf("SOS", "Hold to call $number") + (1..HOLD_SECONDS).map { "$number, $it" } }
    // The lift is a scale: the theme's fast spatial spring (Suite U19).
    val motion = MaterialTheme.motionScheme
    val lift by animateFloatAsState(if (holding) 1.08f else 1f, motion.fastSpatialSpec(), label = "sos")
    val glass = LocalGlass.current
    val shape = ButtonDefaults.textShape
    val colors = ButtonDefaults.textButtonColors()
    // QuietButton's pane: the floating tint, as before the card's tone came to the zones (a text button has no
    // container of its own).
    val pane = if (glass == null || !glass.quiet) glass else remember(glass) {
        GlassLook(glass.dark, glass.ground, glass.halos, zoneTint = glass.floatTint, floatTint = glass.floatTint, accentTint = glass.accentTint, quiet = true)
    }
    val contentPadding = if (glass != null) ButtonDefaults.ContentPadding else ButtonDefaults.TextButtonContentPadding
    // Held, filled in hang up red, the fill's roles: its accent under its onAccent (CustomColors.kt).
    val hangUp = customColors().hangUpFill

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            // Its target is Material's: the pill keeps its look and minimumInteractiveComponentSize reserves
            // LocalMinimumInteractiveComponentSize (48 dp) around it, centred. Its name and its press sit on those
            // reserved bounds (before it in the chain): a touch in the margin lands on the number field under the row
            // first, which a press set on the pill alone would lose to.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#minimumInteractiveComponentSize
            // The hold as TalkBack's own long click, named as Clickable's long click semantics: what a completed
            // hold does.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#applySemantics
            .semantics {
                role = Role.Button
                contentDescription = "Emergency call. Hold to call $number"
                onLongClick("Call $number") {
                    haptics.done()
                    call(number)
                    true
                }
            }
            .pointerInput(number) {
                awaitEachGesture {
                    awaitFirstDown()
                    holding = true
                    haptics.firm()
                    val countdown = scope.launch {
                        for (second in 1..HOLD_SECONDS) {
                            // A countdown: one second per step at an even pace, so it keeps its tween.
                            fill.animateTo(second / HOLD_SECONDS.toFloat(), tween(1000, easing = LinearEasing))
                            if (second < HOLD_SECONDS) haptics.firm()
                        }
                        haptics.done()
                        holding = false
                        call(number)
                        fill.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (countdown.isActive) {
                        countdown.cancel()
                        holding = false
                        if (fill.value < 0.1f) hint = true
                        // The fill's width going back: the theme's fast spatial spring.
                        scope.launch { fill.animateTo(0f, motion.fastSpatialSpec()) }
                    }
                }
            }
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .defaultMinSize(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight)
            .clip(shape)
            .then(if (pane != null) Modifier.glassZone(shape, pane, lens = 1f) else Modifier.background(colors.containerColor))
            // Held, the whole pill turns red and fills with a deeper red.
            .drawBehind {
                if (holding) drawRect(hangUp.accent.copy(alpha = 0.7f))
                drawRect(hangUp.accent, size = size.copy(width = size.width * fill.value))
            }
            .padding(contentPadding)
    ) {
        val style = MaterialTheme.typography.labelLarge
        val scheme = MaterialTheme.colorScheme
        val heldGround = if (pane != null) {
            washedGround(pane.ground, pane.floatTint, hangUp.accent.copy(alpha = 0.7f))
        } else {
            washedGround(scheme.background, hangUp.accent.copy(alpha = 0.7f))
        }
        val heldInk = readableOver(heldGround, hangUp.onAccent, scheme.onSurface, LABEL_CONTRAST, scheme.inverseSurface)
        labels.forEach { candidate ->
            Text(
                candidate,
                style = style,
                // At rest its word in the error role, held the hang up's onAccent, as SosButton drew it.
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/Sos.kt#SosButton
                // Held, by its ratio against the red at 0.7 over the pill's tint and the ground (ZoneSurface.kt's
                // readableOver, point 169), the scheme's inverseSurface weighed when neither pair colour reaches it.
                color = if (holding) heldInk else MaterialTheme.colorScheme.error,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = style.fontSize),
                modifier = if (candidate == label) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }
            )
        }
    }
}

/**
 * The emergency number of the country the phone is in (its network, else
 * its SIM, else the system's region), as the network and the SIM list it.
 * Where one number answers for everything, that one; else the first
 * general one listed; with no list (no SIM), the country's number, else
 * 112, which every phone dials as an emergency.
 */
private fun emergencyNumber(context: Context): String {
    val phone = context.getSystemService(TelephonyManager::class.java)
    val country = listOf(phone?.networkCountryIso, phone?.simCountryIso, Locale.getDefault().country)
        .firstOrNull { !it.isNullOrBlank() }?.lowercase()
    val usual = UnifiedNumbers[country] ?: "112"
    val listed = runCatching {
        try {
            phone.emergencyNumberList.values.flatten()
                .filter { EmergencyNumber.EMERGENCY_SERVICE_CATEGORY_UNSPECIFIED in it.emergencyServiceCategories }
                .map { it.number }
        } catch (e: SecurityException) {
            null
        }
    }.getOrNull().orEmpty()
    return listed.firstOrNull { it == usual } ?: listed.firstOrNull() ?: usual
}

/** Countries whose single emergency number is not 112. */
private val UnifiedNumbers = mapOf(
    "us" to "911", "ca" to "911", "mx" to "911", "pr" to "911",
    "gb" to "999", "au" to "000", "nz" to "111"
)
