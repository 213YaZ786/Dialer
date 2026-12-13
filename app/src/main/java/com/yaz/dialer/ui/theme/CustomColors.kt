package com.yaz.dialer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.blend.Blend
import com.materialkolor.hct.Hct

/*
 * Material's custom colours, as Material Components for Android makes them (Apache-2.0, Google): a colour of the app's
 * own (a reserved colour: the star, the night, the networks) is harmonized with the theme's colorPrimary, then gives
 * its four colour roles at the tones of a light or a dark theme; answer and hang up opt out (customColors below). A
 * filled button uses accent and onAccent, a tint on the surface accent.
 * https://raw.githubusercontent.com/material-components/material-components-android/master/docs/theming/Color.md#L451-L470
 * https://raw.githubusercontent.com/material-components/material-components-android/master/docs/theming/Color.md#L640-L663
 * In Compose through MaterialKolor's material-color-utilities (MIT), the Kotlin port of Google's: its Blend and Hct.
 */

/**
 * Each accent colour, provided as a group of four supplementary colour roles with different luminance, which can be
 * used in the UI to define emphasis and to provide a greater flexibility in expression.
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/ColorRoles.java#ColorRoles
 * Compose's Color in place of a @ColorInt. not ported: getAccent, getOnAccent, getAccentContainer, getOnAccentContainer
 * (Kotlin's properties accent, onAccent, accentContainer and onAccentContainer are their getters).
 *
 * @property accent the accent colour, used as the main colour from the colour role.
 * @property onAccent used for content such as icons and text on top of the accent colour.
 * @property accentContainer used with less emphasis than the accent colour.
 * @property onAccentContainer used for content such as icons and text on top of the accent container colour.
 */
@Immutable
class ColorRoles(
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color
)

// The tones of the four roles in a light theme and in a dark one.
// https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#L56-L59
// https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#L62-L65
private const val TONE_ACCENT_LIGHT = 40
private const val TONE_ON_ACCENT_LIGHT = 100
private const val TONE_ACCENT_CONTAINER_LIGHT = 90
private const val TONE_ON_ACCENT_CONTAINER_LIGHT = 10
private const val TONE_ACCENT_DARK = 80
private const val TONE_ON_ACCENT_DARK = 20
private const val TONE_ACCENT_CONTAINER_DARK = 30
private const val TONE_ON_ACCENT_CONTAINER_DARK = 90

/**
 * Determines if a colour should be considered light or dark (Compose's luminance is ColorUtils.calculateLuminance's
 * relative luminance).
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#isColorLight
 */
fun isColorLight(color: Color): Boolean = color != Color.Transparent && color.luminance() > 0.5f

/**
 * Whether the theme is light: MaterialColors reads the theme's isLightTheme attribute, which a Compose theme has not;
 * its background read by isColorLight instead, as the glass reads it (Glass.kt's dark), so a theme forced in Settings
 * or a poster's dark scheme counts, never the system's mode alone.
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#isLightTheme
 */
fun isLightTheme(scheme: ColorScheme): Boolean = isColorLight(scheme.background)

/**
 * The colour int of the given colour harmonized with the theme's primary (the scheme's in place of the context's
 * colorPrimary).
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#harmonizeWithPrimary
 */
fun harmonizeWithPrimary(scheme: ColorScheme, colorToHarmonize: Int): Int =
    harmonize(colorToHarmonize, scheme.primary.toArgb())

/**
 * Harmonizes any two colours: the design colour's HCT hue blended towards the key colour's, by half their difference
 * and at most 15 degrees, its chroma and tone kept (MaterialKolor's Blend.harmonize, a port of Google's).
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#harmonize
 * https://raw.githubusercontent.com/material-foundation/material-color-utilities/main/java/blend/Blend.java#harmonize
 */
fun harmonize(colorToHarmonize: Int, colorToHarmonizeWith: Int): Int =
    Blend.harmonize(colorToHarmonize, colorToHarmonizeWith)

/**
 * The [ColorRoles] generated from the provided input colour, light or dark as the theme (the scheme in place of the
 * context).
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#getColorRoles
 */
fun getColorRoles(scheme: ColorScheme, color: Int): ColorRoles = getColorRoles(color, isLightTheme(scheme))

/**
 * The [ColorRoles] generated from the provided input colour.
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#L303-L315
 *
 * @param isLightTheme whether the input is light themed or not, true if light theme is enabled.
 */
fun getColorRoles(color: Int, isLightTheme: Boolean): ColorRoles =
    if (isLightTheme) {
        ColorRoles(
            Color(getColorRole(color, TONE_ACCENT_LIGHT)),
            Color(getColorRole(color, TONE_ON_ACCENT_LIGHT)),
            Color(getColorRole(color, TONE_ACCENT_CONTAINER_LIGHT)),
            Color(getColorRole(color, TONE_ON_ACCENT_CONTAINER_LIGHT))
        )
    } else {
        ColorRoles(
            Color(getColorRole(color, TONE_ACCENT_DARK)),
            Color(getColorRole(color, TONE_ON_ACCENT_DARK)),
            Color(getColorRole(color, TONE_ACCENT_CONTAINER_DARK)),
            Color(getColorRole(color, TONE_ON_ACCENT_CONTAINER_DARK))
        )
    }

/**
 * The colour at [tone], its hue and chroma kept (MaterialKolor's Hct is immutable: withTone for setTone).
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#L359-L363
 */
private fun getColorRole(color: Int, tone: Int): Int {
    var hctColor = Hct.fromInt(color)
    hctColor = hctColor.withTone(tone.toDouble())
    return hctColor.toInt()
}

/**
 * The app's own colours, each its seed as the app always had it, harmonized with the theme's primary, then its roles
 * (MDC's recipe: getColorRoles(context, harmonizeWithPrimary(context, color)), Color.md above).
 */
@Immutable
class CustomColors(
    /** The favourite's star (0xFFFFB300). */
    val star: ColorRoles,
    /** A late hour where the caller is (0xFFE39400). */
    val night: ColorRoles,
    /** A protected network, 5G standalone (0xFF1E8E3E). */
    val protectedNetwork: ColorRoles,
    /** An old network, 3G (0xFFE37400). */
    val oldNetwork: ColorRoles,
    /** Answer green, the colour every phone uses (0xFF1E8E3E), never harmonized, at the theme's tones: tints on the surface. */
    val answer: ColorRoles,
    /** Hang up red (0xFFC5221F), never harmonized, at the theme's tones: tints on the surface. */
    val hangUp: ColorRoles,
    /** Answer green at the light tones in every theme: filled containers (accent) under their icon (onAccent). */
    val answerFill: ColorRoles,
    /** Hang up red at the light tones in every theme: filled containers (accent) under their icon (onAccent). */
    val hangUpFill: ColorRoles,
    /** The top of the voice's waves, a light yellow over answer green (0xFFD7F56B). */
    val voice: ColorRoles
)

/**
 * The custom colours of the theme in place, made again only when its primary, its lightness or the call buttons'
 * setting changes. With "Material You call buttons" on (Settings, off by default), answer and hang up take the theme's
 * own roles instead of green and red: answer its primary ones, hang up its error ones, tints and fills alike, so every
 * user of these roles follows (the call screen, the island, Recents' marks, SOS). The setting is read from the app's
 * SettingsStore when Koin holds one (a test without Koin keeps green and red).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/theme/CustomColors.kt#customColors
 */
@Composable
fun customColors(): CustomColors {
    val scheme = MaterialTheme.colorScheme
    val isLightTheme = isLightTheme(scheme)
    val store = remember { org.koin.core.context.GlobalContext.getOrNull()?.getOrNull<com.yaz.dialer.data.settings.SettingsStore>() }
    val materialCallButtons = store?.settings?.collectAsState()?.value?.materialCallButtons ?: false
    return remember(scheme.primary, scheme.primaryContainer, scheme.error, scheme.errorContainer, isLightTheme, materialCallButtons) {
        fun roles(color: Long) = getColorRoles(harmonizeWithPrimary(scheme, color.toInt()), isLightTheme)
        val primaryRoles = ColorRoles(scheme.primary, scheme.onPrimary, scheme.primaryContainer, scheme.onPrimaryContainer)
        val errorRoles = ColorRoles(scheme.error, scheme.onError, scheme.errorContainer, scheme.onErrorContainer)
        if (materialCallButtons) return@remember CustomColors(
            star = roles(0xFFFFB300),
            night = roles(0xFFE39400),
            protectedNetwork = roles(0xFF1E8E3E),
            oldNetwork = roles(0xFFE37400),
            answer = primaryRoles,
            hangUp = errorRoles,
            answerFill = primaryRoles,
            hangUpFill = errorRoles,
            voice = roles(0xFFD7F56B)
        )
        CustomColors(
            star = roles(0xFFFFB300),
            night = roles(0xFFE39400),
            protectedNetwork = roles(0xFF1E8E3E),
            oldNetwork = roles(0xFFE37400),
            // MaterialColors' harmonization is opt-in, a helper the app calls for each colour it chooses to shift
            // (Color.md, "Harmonize a color with colorPrimary"); answer and hang up opt out: a call's convention, not a
            // brand hue, green and red in every theme as Google Phone keeps them. Their seed hue kept; as tints on the
            // surface at the theme's tones (accent 80 by night, readable on dark grounds), as fills at the light tones
            // (accent 40 under onAccent 100) by night too, so a filled button stays saturated under a white icon.
            // https://raw.githubusercontent.com/material-components/material-components-android/master/docs/theming/Color.md#L456-L470
            answer = getColorRoles(0xFF1E8E3E.toInt(), isLightTheme),
            hangUp = getColorRoles(0xFFC5221F.toInt(), isLightTheme),
            answerFill = getColorRoles(0xFF1E8E3E.toInt(), isLightTheme = true),
            hangUpFill = getColorRoles(0xFFC5221F.toInt(), isLightTheme = true),
            voice = roles(0xFFD7F56B)
        )
    }
}
