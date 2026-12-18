package com.yaz.dialer.feature.recents

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.calllog.Rhythm
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneSurface
import androidx.compose.ui.text.style.TextAlign

/**
 * The calls with this person over twelve weeks, one bar a week: spoken
 * calls in the accent, the others in red on top. Under it how much was
 * said in all, and the hour they usually happen at.
 */
// The bars grow once per opening of the number page: [played] is held and saved by the page, so the card made again
// when it scrolls back shows them at full height from its first frame; [onPlayed] tells the page the growth has begun.
// In a right-to-left layout the weeks run from the right, as the words under them do.
// https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/NumberParts.kt#RhythmCard
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RhythmCard(rhythm: Rhythm, played: Boolean = false, onPlayed: () -> Unit = {}, hourLabel: (Int) -> String) {
    val accent = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    // Missed calls in hang up red as the theme's custom colour, a tint on the surface (CustomColors.kt).
    val missedTint = customColors().hangUp.accent
    // The bars rise across the whole card: the theme's slow spatial spring, the scheme's spring for large moves.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    // not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
    val motionScheme = MaterialTheme.motionScheme
    val grow = remember { Animatable(if (played) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!played) {
            onPlayed()
            grow.animateTo(1f, motionScheme.slowSpatialSpec())
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // A card on the page: Material 3's extra large corner (ShapeDefaults,
    // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
    ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            // The stats side by side while the widest, measured on one line in this font and language
            // (TextMeasurer, https://developer.android.com/develop/ui/compose/text/measure-text-layout),
            // fits three times; else one under the other, full width: FlowRow's maxItemsInEachRow with
            // weight (https://developer.android.com/develop/ui/compose/layouts/flow), as PersonActions does.
            val stats = buildList {
                add("${rhythm.calls}" to if (rhythm.calls == 1) "call" else "calls")
                add(talkedLabel(rhythm.talkedSeconds) to "spoken")
                rhythm.usualHour?.let { add(hourLabel(it) to "usual time") }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val valueStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                val labelStyle = MaterialTheme.typography.labelMedium
                val widest = remember(stats, valueStyle, labelStyle, density) {
                    stats.maxOf { (value, label) ->
                        maxOf(
                            measurer.measure(value, valueStyle, softWrap = false, maxLines = 1).size.width,
                            measurer.measure(label, labelStyle, softWrap = false, maxLines = 1).size.width
                        )
                    }.let { with(density) { it.toDp() } }
                }
                val gap = 12.dp
                val perRow = if (widest * stats.size + gap * (stats.size - 1) <= maxWidth) stats.size else 1
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.Bottom,
                    maxItemsInEachRow = perRow
                ) {
                    stats.forEach { (value, label) -> Stat(value, label, Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(16.dp))
            val most = (rhythm.weeks.maxOfOrNull { it.total } ?: 0).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(56.dp)) {
                val n = rhythm.weeks.size
                val gap = 6.dp.toPx()
                val w = (size.width - gap * (n - 1)) / n
                val radius = CornerRadius(w / 2f, w / 2f)
                rhythm.weeks.forEachIndexed { i, week ->
                    val x = if (rtl) size.width - w - i * (w + gap) else i * (w + gap)
                    drawRoundRect(empty, Offset(x, 0f), Size(w, size.height), radius)
                    val talked = size.height * week.talked / most * grow.value
                    val missed = size.height * week.missed / most * grow.value
                    if (missed > 0f) drawRoundRect(missedTint.copy(alpha = 0.7f), Offset(x, size.height - talked - missed), Size(w, missed + talked), radius)
                    if (talked > 0f) drawRoundRect(accent, Offset(x, size.height - talked), Size(w, talked), radius)
                }
            }
            Spacer(Modifier.height(6.dp))
            // The two ends of the weeks, each wrapping whole (the kit's WholeText, as Frontr's folder rows let their
            // name wrap), never cut inside a word at 200 %.
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
            Row {
                WholeText("12 weeks ago", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                WholeText("This week", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 0 min, 12 min, 3 h 05. */
private fun talkedLabel(seconds: Long): String = when {
    seconds < 3600 -> "${(seconds + 59) / 60} min"
    else -> "%d h %02d".format(seconds / 3600, (seconds % 3600) / 60)
}
