package com.yaz.dialer.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.call.PrefixRules
import com.yaz.dialer.core.dial.SalesCalls
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixAction
import com.yaz.dialer.feature.dialpad.DialFormat
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics

/**
 * The start of a number to block or silence: a title that follows the choice, a small field the user shortens or types,
 * one line under it (what it covers in international form, or why it is refused), then Block (rejected before it rings,
 * as the sales calls) or Silence (rings without sound) drawn as ChoiceDialog draws its options: a capsule each, the
 * label alone, the chosen one marked by the accent zone and the check, a tap picking it with the tick haptic (here it
 * only picks: Save closes). The body scrolls as ChoiceDialog's list (FadedEdgeBox), so Save stays in reach at the 200 %
 * font. The field takes the keyboard at once with Compose's FocusRequester recipe
 * (https://developer.android.com/develop/ui/compose/touch-input/focus/change-focus-behavior), as SearchPill does.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#ChoiceDialog
 * not ported: icon, text, danger (no icon, no line above the field, no dangerous choice), onDismiss in the row's onClick (point 130)
 */
@Composable
fun PrefixDialog(
    initial: String,
    region: String?,
    onDismiss: () -> Unit,
    onSave: (BlockedPrefix) -> Unit
) {
    val haptics = rememberHaptics()
    var typed by remember { mutableStateOf(initial) }
    var action by remember { mutableStateOf(PrefixAction.BLOCK) }
    val prefix = remember(typed, region) { PrefixRules.normalize(typed, region) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val options = listOf(PrefixAction.BLOCK to "Block", PrefixAction.SILENCE to "Silence")

    ZoneAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (action == PrefixAction.SILENCE) "Silence numbers starting with" else "Block numbers starting with") },
        text = {
            FadedEdgeBox(horizontalAlignment = Alignment.CenterHorizontally) {
                // Inside a dialog: Material 3's large corner (ShapeDefaults,
                // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
                ZoneSurface(shape = ShapeDefaults.Large, modifier = Modifier.fillMaxWidth()) {
                    BasicTextField(
                        value = typed,
                        onValueChange = { v ->
                            typed = v.filterIndexed { i, c -> c.isDigit() || c == ' ' || (c == '+' && i == 0) }.take(24)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).focusRequester(focus),
                        decorationBox = { field ->
                            if (typed.isEmpty()) Text("Start of the number", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field()
                        }
                    )
                }
                // One line: what the prefix covers, or why it is refused; nothing while the field is empty.
                if (typed.isNotBlank()) {
                    Text(
                        if (prefix != null) "Covers " + DialFormat.asYouType(prefix, region.orEmpty().ifEmpty { "ZZ" }) + "…"
                        else "Needs at least ${PrefixRules.MIN_DIGITS} digits after the country code",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (prefix == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                // Block and Silence as ChoiceDialog's options: a capsule each, the chosen one in the accent zone, checked.
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#ChoiceDialog
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { (value, label) ->
                        val chosen = value == action
                        ZoneSurface(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { this.selected = chosen },
                            shape = CircleShape,
                            accent = chosen,
                            onClick = {
                                haptics.tick()
                                action = value
                            }
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (chosen) {
                                    Tick(Color.Unspecified)
                                    Spacer(Modifier.size(8.dp))
                                }
                                Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            BoldButton(
                filled = true,
                enabled = prefix != null,
                onClick = {
                    if (prefix != null) {
                        haptics.firm()
                        onSave(BlockedPrefix(prefix, typed.trim().replace(Regex("\\s+"), " "), action))
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * The check of the chosen option, in the label's colour ([Color.Unspecified]: the zone's text colour): ChoiceDialog's
 * Tick, the three-point path of Material 3's Checkbox.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/ChoiceDialog.kt#Tick
 */
@Composable
private fun Tick(color: Color) {
    val ink = if (color == Color.Unspecified) LocalContentColor.current else color
    Canvas(Modifier.size(18.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.5f)
            lineTo(size.width * 0.4f, size.height * 0.7f)
            lineTo(size.width * 0.8f, size.height * 0.3f)
        }
        drawPath(path, ink, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The country a typed national prefix is read in: the network's, else the SIM's, else the language's. */
@Composable
fun rememberPrefixRegion(): String? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember { SalesCalls.country(context)?.uppercase() }
}
