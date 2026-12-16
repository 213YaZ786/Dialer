package com.yaz.dialer.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.yaz.dialer.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * Dialer's loading mark, the launcher icon in motion: the disc breathes
 * and the handset rocks a little, as a phone rings. The disc is the icon's: a grey body multiplied by
 * the theme's accent, its white rim over it, the handset on top.
 *
 * [progress] from 0 to 1 moves the handset as far as a gesture has gone.
 * While [running] it moves on its own.
 */
@Composable
fun LoadingMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    running: Boolean = true,
    progress: Float = 0f
) {
    val body = ImageBitmap.imageResource(R.drawable.dial_mark_body)
    val shine = ImageBitmap.imageResource(R.drawable.dial_mark_shine)
    val handset = ImageBitmap.imageResource(R.drawable.dial_mark_handset)
    // The theme's own colour, as the themed icon takes its colours from the theme: https://raw.githubusercontent.com/LineageOS/android_frameworks_libs_systemui/lineage-23.0/iconloaderlib/src/com/android/launcher3/icons/mono/ThemedIconDrawable.kt#getColors
    // not ported: ThemedIconDrawable's drawing, constant state and disabled filter (the mark keeps its own three layers).
    val accent = MaterialTheme.colorScheme.primary
    val tint = remember(accent) { ColorFilter.tint(accent, BlendMode.Modulate) }

    // A loop's clock running at an even pace, which the ring's phases are read from: a spring has no target here,
    // so it keeps its linear tween.
    val transition = rememberInfiniteTransition(label = "ringing")
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(LOOP_MILLIS, easing = LinearEasing), RepeatMode.Restart),
        label = "ring"
    )
    val t = if (running) clock else progress.coerceIn(0f, 1f) * 0.5f

    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f * DISC
        // The disc breathes and the handset rocks; no rings around the mark (SMS's LoadingMark, 2026-10-28).
        val breath = 1f + 0.035f * sin(2f * PI.toFloat() * t * 2f)
        val rock = 4f * sin(2f * PI.toFloat() * t * 4f) * (if (running) 1f else progress)
        scale(breath) {
            layer(body, r, tint)
            layer(shine, r, null)
            rotate(rock) { layer(handset, r, null) }
        }
    }
}

private fun DrawScope.layer(image: ImageBitmap, r: Float, filter: ColorFilter?) {
    val side = (r * 2f).toInt()
    drawImage(
        image,
        dstOffset = IntOffset((center.x - r).toInt(), (center.y - r).toInt()),
        dstSize = IntSize(side, side),
        colorFilter = filter,
        filterQuality = FilterQuality.High
    )
}

/** The disc's share of the mark. */
private const val DISC = 0.70f
private const val LOOP_MILLIS = 2400
