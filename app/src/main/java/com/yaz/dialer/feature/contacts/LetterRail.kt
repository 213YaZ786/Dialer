package com.yaz.dialer.feature.contacts

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.rememberHaptics
import kotlin.math.roundToInt

/**
 * The letters of the list on a slim pane of glass at the edge: the finger
 * slides along it and the list jumps from letter to letter, a tick each,
 * the letter large beside the finger.
 */
@Composable
fun LetterRail(letters: List<String>, onLetter: (String) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val jump by rememberUpdatedState(onLetter)
    var height by remember { mutableFloatStateOf(1f) }
    var touched by remember { mutableStateOf<String?>(null) }
    var fingerY by remember { mutableFloatStateOf(0f) }

    // The rail keeps within the room it is given: the letters shrink to fit its height first (the 200 % font,
    // a long alphabet), a minimum width and a minimum indicator instead of fixed sizes
    // (https://developer.android.com/develop/ui/compose/accessibility/scalable-content).
    BoxWithConstraints(modifier) {
    val base = MaterialTheme.typography.labelSmall
    val natural = with(density) { base.lineHeight.toDp() } + 2.dp
    val room = (maxHeight - 16.dp) / letters.size.coerceAtLeast(1)
    val fit = (room / natural).coerceIn(0.5f, 1f)
    val letterStyle = base.copy(fontSize = base.fontSize * fit, lineHeight = base.lineHeight * fit)
    Row(verticalAlignment = Alignment.Top) {
        // The letter under the finger, large, level with it. A small part: it pops on the theme's fast spatial spring,
        // its fades the effects specs (in on the default one, out on the fast one).
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
        // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
        val motionScheme = MaterialTheme.motionScheme
        // The rail as FlorisBoard's ImeUi row: the one-handed side read from the settings, the large letter laid before
        // the strip for END (a right hand, the strip at the screen's end) and after it for START (Settings'
        // Left-handed, the strip at the screen's start), each keeping its own layout, the strip's paddings on its side.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
        // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
        // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        val bubble: @Composable () -> Unit = { Box(Modifier.widthIn(min = 64.dp)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = touched != null,
                enter = scaleIn(motionScheme.fastSpatialSpec(), initialScale = 0.6f) + fadeIn(motionScheme.defaultEffectsSpec()),
                exit = scaleOut(motionScheme.fastSpatialSpec(), targetScale = 0.6f) + fadeOut(motionScheme.fastEffectsSpec()),
                modifier = Modifier.offset { IntOffset(0, (fingerY - with(density) { 28.dp.toPx() }).roundToInt()) }
            ) {
                var last by remember { mutableStateOf("") }
                touched?.let { last = it }
                // A transient indicator that does nothing when touched: a large plain letter, no zone.
                Box(contentAlignment = Alignment.Center, modifier = Modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp)) {
                    Text(
                        last,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        } }
        // The finger is read on Material's minimum target, LocalMinimumInteractiveComponentSize (48 dp) wide from the
        // screen's edge, laid over the list's end as LineageOS's Dialer lays its FastScroller match_parent over the
        // RecyclerView in a FrameLayout, the scroll bar aligned to the end with its padding to the edge inside the touch
        // (Apache-2.0, The Android Open Source Project, The LineageOS Project). The strip keeps its 28 dp look 6 dp from
        // the edge; the touch spills 8 dp onto the cards' end padding, the list keeping 40 dp of room (ContactsScreen).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/fragment_contacts.xml#fast_scroller
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#LocalMinimumInteractiveComponentSize
        val strip: @Composable () -> Unit = { Box(
            contentAlignment = if (oneHandedMode == OneHandedMode.START) Alignment.TopStart else Alignment.TopEnd,
            modifier = Modifier
                .widthIn(min = LocalMinimumInteractiveComponentSize.current)
                .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                .semantics { contentDescription = "Jump to a letter" }
                .pointerInput(letters) {
                    fun at(y: Float): String {
                        fingerY = y.coerceIn(0f, height)
                        val i = (fingerY / height * letters.size).toInt().coerceIn(0, letters.size - 1)
                        return letters[i]
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var current = at(down.position.y)
                        touched = current
                        haptics.tick()
                        jump(current)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            val letter = at(change.position.y)
                            if (letter != current) {
                                current = letter
                                touched = letter
                                haptics.tick()
                                jump(letter)
                            }
                        }
                        touched = null
                    }
                }
        ) {
        ZoneSurface(
            // A chip beside the list: Material 3's large corner (ShapeDefaults,
            // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
            shape = ShapeDefaults.Large,
            modifier = Modifier
                .padding(start = if (oneHandedMode == OneHandedMode.START) 6.dp else 0.dp, end = if (oneHandedMode == OneHandedMode.END) 6.dp else 0.dp)
                .widthIn(min = 28.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 8.dp)) {
                letters.forEach { letter ->
                    Text(
                        letter,
                        style = letterStyle,
                        fontWeight = if (letter == touched) FontWeight.Bold else FontWeight.Medium,
                        color = if (letter == touched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }
        } }
        if (oneHandedMode == OneHandedMode.END) {
            bubble()
            Spacer(Modifier.width(6.dp))
            strip()
        } else {
            strip()
            Spacer(Modifier.width(6.dp))
            bubble()
        }
    }
    }
}
