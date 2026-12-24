package com.yaz.dialer.feature.call

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import com.yaz.dialer.core.dial.ContactLook
import com.yaz.dialer.core.dial.PhoneEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * A person's poster behind the whole call screen, as set in the Contacts
 * app: their large photo full screen, zoomed in with the chosen point at
 * the centre, darker towards the controls; a photo too small for that leaves
 * only the contact's ground. It settles in on arrival.
 */
@Composable
internal fun PosterStage(entry: PhoneEntry) {
    val context = LocalContext.current
    val look = entry.look
    val photo by produceState<ImageBitmap?>(null, entry.contactId) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, entry.contactId.toString())
                val bytes = ContactsContract.Contacts.openContactPhotoInputStream(context.contentResolver, uri, true)?.use { it.readBytes() } ?: return@runCatching null
                // Read at about the screen's size: a full photo can be much larger.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                // A small photo (a 96 px thumbnail only) is never stretched over the screen: it needs a shorter side of
                // at least half the screen's, else the colour and the monogram stand alone. LineageOS Dialer's
                // ContactGridManager shows the photo in a round, never enlarged to the screen (Apache-2.0,
                // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/contactgrid/ContactGridManager.java).
                val screen = context.resources.displayMetrics
                if (minOf(bounds.outWidth, bounds.outHeight) * 2 < minOf(screen.widthPixels, screen.heightPixels)) return@runCatching null
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    // The poster settles as a scale, the expressive scheme's default spatial spring; its fade rides on it, held within 0
    // and 1 when the spring overshoots.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
    val settle = remember { Animatable(0f) }
    val settleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) { settle.animateTo(1f, settleSpec) }
    val accent = MaterialTheme.colorScheme.primary
    val tone = look?.color?.let { Color(it) } ?: accent
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            alpha = settle.value.coerceIn(0f, 1f)
            val s = 1.06f - 0.06f * settle.value
            scaleX = s
            scaleY = s
        }
    ) {
        val image = photo
        if (image != null) {
            Canvas(Modifier.fillMaxSize()) {
                val w = image.width.toFloat()
                val h = image.height.toFloat()
                val zoom = look?.zoom ?: 1f
                val scale = max(size.width / w, size.height / h) * zoom
                // The chosen point of the photo at the centre, the photo always covering the screen.
                val fx = (look?.x ?: 0.5f) * w * scale
                val fy = (look?.y ?: 0.4f) * h * scale
                val left = (size.width / 2f - fx).coerceIn(size.width - w * scale, 0f)
                val top = (size.height / 2f - fy).coerceIn(size.height - h * scale, 0f)
                drawImage(
                    image,
                    dstOffset = IntOffset(left.toInt(), top.toInt()),
                    dstSize = IntSize((w * scale).toInt(), (h * scale).toInt())
                )
                // LineageOS's dark layer under a call's words over a picture, from the top to below the words,
                // then deepening towards the controls.
                drawRect(Brush.verticalGradient(0f to VideocallOverlayBackground, 0.45f to VideocallOverlayBackground, 1f to Color.Black.copy(alpha = 0.82f)))
            }
        } else {
            // The photo was too small to be a poster: only the ground (the monogram is gone).
            ContactGround(tone)
        }
    }
}

/**
 * The black layer under a call's words over a picture or a film, InCallUI's videocall_overlay_background_color, at
 * Media3's value for controls over a video: white words on it reach a label's 4.5:1 over a white picture too
 * (InCallUI's #7E000000 gives 4.0).
 * https://raw.githubusercontent.com/androidx/media/release/libraries/ui/src/main/res/values/colors.xml#exo_black_opacity_60
 */
internal val VideocallOverlayBackground = Color(0x98000000)

/**
 * The ground of a saved contact's call screen: black, a light of the contact's colour, a shade towards the
 * controls. Moved as it was from PosterStage's no-photo branch:
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/call/Poster.kt#PosterStage
 */
@Composable
internal fun ContactGround(tone: Color) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black)
        // Deep enough for white words whatever the colour, a pale one included.
        val core = androidx.compose.ui.graphics.lerp(tone, Color.Black, 0.35f)
        val edge = androidx.compose.ui.graphics.lerp(tone, Color.Black, 0.75f)
        drawRect(Brush.radialGradient(listOf(core, edge, Color.Black), center = Offset(size.width / 2f, size.height * 0.42f), radius = size.maxDimension * 0.7f))
        drawRect(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)))
    }
}

/** The call screen over a poster: the dark colours of the wallpaper, and glass made for them. */
@Composable
internal fun PosterTheme(on: Boolean, content: @Composable () -> Unit) {
    if (!on) return content()
    val context = LocalContext.current
    val scheme = remember { androidx.compose.material3.dynamicDarkColorScheme(context) }
    val outer = com.yaz.dialer.ui.glass.LocalGlass.current
    // The window's quiet glass kept over the poster (DialerSurface's rememberGlassLook(..., quiet = true), as SMS's AppSurface).
    val look = com.yaz.dialer.ui.glass.rememberGlassLook(
        scheme, outer != null, quiet = outer?.quiet ?: false, liquidZones = outer?.liquidZones ?: false
    )
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.yaz.dialer.ui.glass.LocalGlass provides look,
            androidx.compose.material3.LocalContentColor provides scheme.onBackground
        ) { content() }
    }
}

/**
 * A poster chosen in Contacts: zoom, x, y or style off the default. LookCodec writes them only when they differ
 * (Json encodeDefaults = false; Stored's defaults zoom 1f, x 0.5f, y 0.4f, style "classic"):
 * https://github.com/213YaZ786/Contacts/blob/main/app/src/main/java/com/yaz/contacts/core/contacts/LookCodec.kt#Stored
 */
internal fun posterChosen(look: ContactLook.Look?): Boolean =
    look != null && (look.zoom != 1f || look.x != 0.5f || look.y != 0.4f || look.style != "classic")

/** The name on a poster, in the style chosen in the Contacts app. */
internal fun posterNameStyle(base: TextStyle, style: String): TextStyle = when (style) {
    "bold" -> base.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.02).em)
    "light" -> base.copy(fontWeight = FontWeight.ExtraLight)
    "serif" -> base.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic)
    "round" -> base.copy(fontWeight = FontWeight.SemiBold)
    else -> base.copy(fontWeight = FontWeight.Medium)
}

/** The name as the poster shows it: capitals for the bold style. */
internal fun posterName(name: String, style: String) = if (style == "bold") name.uppercase() else name
