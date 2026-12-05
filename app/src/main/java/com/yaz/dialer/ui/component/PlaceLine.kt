package com.yaz.dialer.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.Place
import com.yaz.dialer.core.dial.Places
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.customColors
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The place of [number], worked out off the main thread; null while unknown. */
@Composable
fun rememberPlace(number: String): Place? {
    val context = LocalContext.current
    return produceState<Place?>(null, number) {
        value = withContext(Dispatchers.Default) { Places.of(number, Numbers.countryIso(context)) }
    }.value
}

/** What to say of a place, or nothing when it would only be noise. */
data class PlaceWords(val name: String?, val time: String?, val night: Boolean)

/**
 * A number from abroad says where and, when its clock differs from the
 * phone's, the time there; a landline from home says its city unless the
 * person is a contact; a mobile from home says nothing.
 */
@Composable
fun placeWords(place: Place?, known: Boolean): PlaceWords? {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // The time there moves on, to the minute.
    LaunchedEffect(place?.zone) {
        while (place?.zone != null) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    place ?: return null
    val there = place.zone?.let { ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), it) }
    val differs = there != null && there.offset != ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(now))
    val name = place.name?.takeIf { place.abroad || !known }
    if (name == null && !differs) return null
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val time = if (differs) "${there!!.format(DateTimeFormatter.ofPattern(pattern))} there" else null
    return PlaceWords(name, time, differs && Places.isNight(there!!.hour))
}

/**
 * The place line under a number: "Madrid, Spain" then "23:40 there" after a gap, the time in amber with a moon at night.
 * It holds one line of its style from the first frame, its answer in or saying nothing, so what sits above or below it
 * never moves; the words only fade in and out, on the theme's default effects spec (an alpha, nothing expands). Its
 * style is labelLarge, [small] or not (labelMedium is 12 sp, under the suite's 14); [small] keeps the moon smaller.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
 * not ported: expressive (the theme's MotionScheme.expressive(), Theme.kt)
 */
@Composable
fun PlaceLine(number: String, known: Boolean, modifier: Modifier = Modifier, small: Boolean = false) {
    val words = placeWords(rememberPlace(number), known)
    var last by remember { mutableStateOf(words) }
    words?.let { last = it }
    val style = MaterialTheme.typography.labelLarge
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    val shown by animateFloatAsState(if (words != null) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "place")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.heightIn(min = lineHeight).graphicsLayer { alpha = shown }
    ) {
        val w = last ?: return@Row
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        // The colour of a late hour: amber as the theme's custom colour, its accent, a tint on the surface (CustomColors.kt).
        val night = customColors().night.accent
        w.name?.let {
            Text(it, style = style, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        // A gap between the place and the time, no sign (the user's rule: plain text, 2026-10-28).
        if (w.name != null && w.time != null) Spacer(Modifier.width(12.dp))
        w.time?.let {
            if (w.night) {
                Icon(AppIcons.Night, contentDescription = "Night there", tint = night, modifier = Modifier.size(if (small) 12.dp else 14.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(it, style = style, color = if (w.night) night else muted, maxLines = 1)
        }
    }
}
