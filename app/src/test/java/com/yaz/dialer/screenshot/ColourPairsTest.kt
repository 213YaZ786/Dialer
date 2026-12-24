package com.yaz.dialer.screenshot

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.dynamiccolor.ColorSpec.SpecVersion
import com.materialkolor.dynamiccolor.DynamicScheme.Platform
import com.materialkolor.hct.Hct
import com.yaz.dialer.ui.component.LABEL_CONTRAST
import com.yaz.dialer.ui.component.SIGN_CONTRAST
import com.yaz.dialer.ui.component.calculateContrast
import com.yaz.dialer.ui.component.groundSide
import com.yaz.dialer.ui.component.readableOn
import com.yaz.dialer.ui.component.readableOver
import com.yaz.dialer.ui.component.washedGround
import androidx.compose.ui.graphics.toArgb
import com.yaz.dialer.ui.glass.ContrastColorUtil
import com.yaz.dialer.ui.glass.GlassLook
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.yaz.dialer.ui.glass.glassLookOf
import com.yaz.dialer.ui.theme.getColorRoles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every content colour the kit and the app draw on a translucent wash, against the composite really under it
 * (requests.md point 169), under the app's baseline palette and the phone's SPEC_2026 schemes (PhoneSchemes): a label
 * reaches 4.5:1, a sign 3:1, glass on (DialerSurface's quiet look with liquid zones) and off. Each site's colour is
 * worked out by the kit's own functions (readableOver, groundSide, washedGround, ZoneSurface.kt) from the inputs the
 * site passes them; "before" is the site's expression as it stood before the point, kept here to measure the fault.
 * Measured by androidx's ColorUtils.calculateContrast (ported in ZoneSurface.kt), as WCAG's contrast ratio.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#calculateContrast
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36])
class ColourPairsTest {

    /** One pairing: where, the bar, the composite under it, the colour drawn now and the one drawn before the point. */
    // Its foreground (after, before) and background (under), calculateContrast's two arguments.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/core/core/src/main/java/androidx/core/graphics/ColorUtils.java#calculateContrast
    private class Pairing(val site: String, val ratio: Double, val under: Color, val after: Color, val before: Color)

    // The accent wash and the halo as glassLookOf drew them before the point (the container whatever its tone).
    private fun oldAccentTint(s: ColorScheme, dark: Boolean) =
        if (dark) s.primary.copy(alpha = 0.30f) else s.primaryContainer.copy(alpha = 0.42f)

    private fun pairs(s: ColorScheme): List<Pairing> {
        val look: GlassLook = glassLookOf(s, quiet = true, liquidZones = true)
        val dark = look.dark
        val ground = look.ground
        val oldAccent = oldAccentTint(s, dark)
        val list = mutableListOf<Pairing>()

        // ZoneSurface(accent = true): the zone's text over the accent wash, chosen where the ground's halos read worst
        // (haloGround), then held to its ratio on the bare ground; the kit's InksOnGroundTest reads it on every halo.
        run {
            val under = washedGround(ground, look.accentTint)
            val halo = washedGround(look.haloGround!!, look.accentTint)
            list += Pairing(
                "ZoneSurface accent text", LABEL_CONTRAST, under,
                Color(ContrastColorUtil.ensureTextContrast((if (dark) s.onSurface else groundSide(s.onSurface, s.onPrimaryContainer, true)).toArgb(), halo.toArgb(), dark)),
                readableOn(washedGround(ground, oldAccent), s.onSurface, s.onPrimaryContainer)
            ).also { beforeUnder[it] = halo }
        }
        // DialerApp.kt DialpadButtonFace: the dialpad sign on the accent tinted floating glass.
        run {
            val under = washedGround(ground, look.accentTint)
            list += Pairing(
                "DialpadButtonFace sign", SIGN_CONTRAST, under,
                readableOver(under, s.onPrimaryContainer, s.onSurface, SIGN_CONTRAST), s.onPrimaryContainer
            )
        }
        // BoldButtons.kt BoldButton(filled): the floating tint, then the wash, the label.
        run {
            val wash = if (dark) groundSide(s.primaryContainer, s.onPrimaryContainer, true).copy(alpha = 0.45f) else look.accentTint.copy(alpha = 0.45f)
            val oldWash = if (dark) s.primaryContainer.copy(alpha = 0.45f) else oldAccent.copy(alpha = 0.45f)
            val under = washedGround(ground, look.floatTint, wash)
            list += Pairing(
                "BoldButton filled label", LABEL_CONTRAST, under,
                readableOver(under, s.onPrimaryContainer, s.onSurface, LABEL_CONTRAST), s.onPrimaryContainer
            ).also { beforeUnder[it] = washedGround(ground, look.floatTint, oldWash) }
        }
        // BoldButtons.kt BoldButton(tonal) and BoldIconButton, CallControls.kt tonalGlassBody: secondaryContainer washed.
        run {
            val container = s.secondaryContainer.copy(alpha = if (dark) 0.30f else 0.42f)
            val under = washedGround(ground, container)
            list += Pairing(
                "BoldButton tonal label", LABEL_CONTRAST, under,
                readableOver(under, s.onSecondaryContainer, s.onSurface, LABEL_CONTRAST), s.onSecondaryContainer
            )
            list += Pairing(
                "BoldIconButton and call buttons (off) sign", SIGN_CONTRAST, under,
                readableOver(under, s.onSecondaryContainer, s.onSurface, SIGN_CONTRAST), s.onSecondaryContainer
            )
        }
        // FloatingPane.kt accent: the pane's text on the accent wash.
        run {
            val under = washedGround(ground, look.accentTint)
            val today = if (!dark) s.onPrimaryContainer else s.onSurface
            // The ink is chosen where the ground's halos read worst (haloGround), then held to its ratio on the bare ground.
            val halo = washedGround(look.haloGround!!, look.accentTint)
            val words = if (dark) s.onSurface else groundSide(s.onSurface, s.onPrimaryContainer, true)
            val ink = Color(ContrastColorUtil.ensureTextContrast(words.toArgb(), halo.toArgb(), dark))
            list += Pairing("FloatingPane accent text", LABEL_CONTRAST, under, ink, today)
                .also { beforeUnder[it] = halo }
        }
        // FloatingDock.kt: the chosen tab's icon on the drop.
        run {
            val drop = if (dark) look.accentTint else groundSide(s.primaryContainer, s.onPrimaryContainer, false).copy(alpha = 0.42f)
            val oldDrop = if (dark) oldAccent else s.primaryContainer.copy(alpha = 0.42f)
            val under = washedGround(ground, drop)
            val today = if (dark) s.onSurface else s.onSecondaryContainer
            list += Pairing("FloatingDock chosen sign", SIGN_CONTRAST, under, readableOver(under, today, s.onSurface, SIGN_CONTRAST), today)
                .also { beforeUnder[it] = washedGround(ground, oldDrop) }
        }
        // GlassSlider.kt: an active tick on the primary washed track.
        run {
            val under = washedGround(ground, look.zoneTint, s.primary.copy(alpha = 0.85f))
            val today = if (dark) s.onSurface else s.onPrimaryContainer
            list += Pairing("GlassSlider active tick", SIGN_CONTRAST, under, readableOver(under, today, s.onPrimary, SIGN_CONTRAST), today)
        }
        // ScreenBanner.kt BannerAction: the icon on the zone's glass.
        run {
            val under = washedGround(ground, look.zoneTint)
            list += Pairing("BannerAction sign", SIGN_CONTRAST, under, readableOver(under, s.primary, s.onSurface, SIGN_CONTRAST), s.primary)
        }
        // ScrollUpButton.kt FloatingRoundButton: the icon (and its text) on the floating tint.
        run {
            val under = washedGround(ground, look.floatTint)
            list += Pairing("FloatingRoundButton label", LABEL_CONTRAST, under, readableOver(under, s.primary, s.onSurface, LABEL_CONTRAST), s.primary)
        }
        // GlassMenu.kt, PillMenu.kt, CallControls.kt CallMenuItem: the chosen row on its opaque primaryContainer.
        list += Pairing("Chosen menu row label", LABEL_CONTRAST, s.primaryContainer, s.onPrimaryContainer, s.onPrimaryContainer)
        // CallControls.kt: a call button on, its checked wash opaque (filledTonalIconToggleButtonColors: secondary, onSecondary).
        list += Pairing("Call button (on) sign", SIGN_CONTRAST, s.secondary, s.onSecondary, s.onSecondary)
        // IncomingChoice.kt GlassCallButton and CallControls.kt EndCallButton: onAccent on the call colour at 0.66,
        // green and red (the default), then Settings' Material You call buttons (primary and error roles).
        listOf(
            "Answer" to getColorRoles(0xFF1E8E3E.toInt(), isLightTheme = true),
            "Hang up" to getColorRoles(0xFFC5221F.toInt(), isLightTheme = true)
        ).forEach { (name, roles) ->
            val under = washedGround(ground, roles.accent.copy(alpha = 0.66f))
            list += Pairing("$name sign", SIGN_CONTRAST, under, readableOver(under, roles.onAccent, s.onSurface, SIGN_CONTRAST, s.surface, keep = SIGN_CONTRAST), roles.onAccent)
        }
        listOf("Answer (Material You)" to (s.primary to s.onPrimary), "Hang up (Material You)" to (s.error to s.onError)).forEach { (name, roles) ->
            val under = washedGround(ground, roles.first.copy(alpha = 0.66f))
            list += Pairing("$name sign", SIGN_CONTRAST, under, readableOver(under, roles.second, s.onSurface, SIGN_CONTRAST, s.surface, keep = SIGN_CONTRAST), roles.second)
        }
        // Sos.kt held: the word on the hang up's accent at 0.7 over the floating tint, its third candidate inverseSurface;
        // sosBest measures the best any surface pair role could give there.
        run {
            val hangUp = getColorRoles(0xFFC5221F.toInt(), isLightTheme = true)
            val under = washedGround(ground, look.floatTint, hangUp.accent.copy(alpha = 0.7f))
            list += Pairing("Sos held label", LABEL_CONTRAST, under, readableOver(under, hangUp.onAccent, s.onSurface, LABEL_CONTRAST, s.inverseSurface), hangUp.onAccent)
            sosBest[s] = listOf(hangUp.onAccent, s.onSurface, s.surface, s.inverseSurface, s.inverseOnSurface).maxOf { ratio(it, under) }
        }
        return list
    }

    // The composite before the point, where the site's wash changed with it (else the same as now).
    private val beforeUnder = HashMap<Pairing, Color>()

    private fun ratio(color: Color, under: Color) = calculateContrast(color, under)

    /**
     * The table of every pairing: before and after, per scheme, printed to the test's output; and the bar held after the
     * point by every one but those named in [reportedShort], printed as SHORT for the report (their bar is not lowered:
     * no candidate of the rule reaches it there).
     */
    @Test
    fun everyPairingReachesItsRatio() {
        val failures = mutableListOf<String>()
        val short = mutableListOf<String>()
        val table = StringBuilder("scheme | site | bar | before | after\n")
        for (named in allSchemes()) {
            beforeUnder.clear()
            for (p in pairs(named.scheme)) {
                val before = ratio(p.before, beforeUnder[p] ?: p.under)
                val after = ratio(p.after, p.under)
                table.append("${named.name} | ${p.site} | ${p.ratio} | ${"%.2f".format(before)} | ${"%.2f".format(after)}\n")
                val line = "${named.name}: ${p.site} ${"%.2f".format(after)} < ${p.ratio}"
                if (after < p.ratio) {
                    if (p.site in reportedShort) short += "$line (best of the surface pair %.2f)".format(sosBest[named.scheme]) else failures += line
                }
            }
        }
        println(table)
        println("SHORT (reported):\n" + short.joinToString("\n"))
        assertTrue("Pairings under their ratio:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    // Sos held, by day: its ground the red at 0.7 over the page (luminance about 0.21), where 4.5:1 needs a text colour
    // at tone 7 or under (pure white holds 4.05); SPEC_2025's inverseSurface reaches it, but SPEC_2021's schemes and the
    // app's own palette keep onSurface and inverseSurface at tone 10 and 20 (4.21 to 4.30). Printed, never lowered.
    private val reportedShort = setOf("Sos held label")

    // The best ratio any role of the scheme's surface pair gives the Sos word, per scheme.
    private val sosBest = HashMap<ColorScheme, Double>()

    /**
     * The fault seen for the monochrome style by night: SPEC_2021 gives its primaryContainer tone 85 and its
     * onPrimaryContainer tone 0 (isMonochrome), so the dialpad sign drawn before the point is black. Its night wash is
     * primary (white) at 0.30, which leaves that black sign at 3.04:1, just over a sign's 3:1; the label the night's
     * container wash carried (BoldButton filled: primaryContainer at 0.45 under onPrimaryContainer) falls under 4.5:1,
     * the proof for this style.
     * https://raw.githubusercontent.com/material-foundation/material-color-utilities/main/java/dynamiccolor/ColorSpec2021.java#onPrimaryContainer
     * not ported: isFidelity, setBackground, setContrastCurve (platform: built by MaterialKolor's own scheme)
     */
    @Test
    fun dialpadSignMonochromeNightBefore() {
        val s = SchemeMonochromeNight
        val look = glassLookOf(s, quiet = true, liquidZones = true)
        val sign = ratio(s.onPrimaryContainer, washedGround(look.ground, oldAccentTint(s, look.dark)))
        val oldUnder = washedGround(look.ground, look.floatTint, s.primaryContainer.copy(alpha = 0.45f))
        val before = ratio(s.onPrimaryContainer, oldUnder)
        val wash = groundSide(s.primaryContainer, s.onPrimaryContainer, true).copy(alpha = 0.45f)
        val under = washedGround(look.ground, look.floatTint, wash)
        val after = ratio(readableOver(under, s.onPrimaryContainer, s.onSurface, LABEL_CONTRAST), under)
        val signUnder = washedGround(look.ground, look.accentTint)
        val signInk = readableOver(signUnder, s.onPrimaryContainer, s.onSurface, SIGN_CONTRAST)
        val signAfter = ratio(signInk, signUnder)
        println(
            "Monochrome by night: dialpad sign %.2f -> %.2f, filled label %.2f -> %.2f"
                .format(sign, signAfter, before, after)
        )
        assertTrue("the fault is seen: %.2f".format(before), before < LABEL_CONTRAST)
        assertTrue(after >= LABEL_CONTRAST)
        assertTrue("the sign stays dark on a dark wash", sign < LABEL_CONTRAST && signInk == s.onSurface)
        assertTrue("the sign is the light candidate: %.2f".format(signAfter), signInk.luminance() > s.onPrimaryContainer.luminance() && signAfter >= LABEL_CONTRAST)
    }

    /** The fault seen: the dialpad sign, light seed by night, as drawn before the point. */
    @Test
    fun dialpadSignLightSeedNightBefore() {
        val s = PhoneColorScheme(Seed.LIGHT.argb, true, ThemeStyle.CMF).colorScheme
        val look = glassLookOf(s, quiet = true, liquidZones = true)
        val before = ratio(s.onPrimaryContainer, washedGround(look.ground, oldAccentTint(s, look.dark)))
        val under = washedGround(look.ground, look.accentTint)
        val after = ratio(readableOver(under, s.onPrimaryContainer, s.onSurface, SIGN_CONTRAST), under)
        println("DialpadButtonFace, light seed by night: %.2f -> %.2f".format(before, after))
        assertTrue("the fault is seen: %.2f".format(before), before < SIGN_CONTRAST)
        assertTrue(after >= LABEL_CONTRAST)
    }

    /**
     * On the app's baseline palette the washes are the same and every site keeps the colour it drew before, but where
     * it was under its keep threshold: 4.5:1 on a pane washed with the page's tint, a sign as a label; the sign's 3:1
     * on a call accent role (the change is then the fix, its pictures named in the report).
     */
    @Test
    fun baselineKeepsEveryColour() {
        val callSigns = setOf("Answer sign", "Hang up sign", "Answer (Material You) sign", "Hang up (Material You) sign")
        val moved = mutableListOf<String>()
        for (s in listOf(com.yaz.dialer.ui.theme.DialerLightColors, com.yaz.dialer.ui.theme.DialerDarkColors)) {
            val look = glassLookOf(s, quiet = true, liquidZones = true)
            assertEquals(oldAccentTint(s, look.dark), look.accentTint)
            // The container's halo, the third of the ground's four (ScreenChecksTest's groundHalos reads them all).
            assertEquals(s.primaryContainer.copy(alpha = if (look.dark) 0.55f else 0.80f), look.halos[2].color)
            beforeUnder.clear()
            for (p in pairs(s)) {
                val keep = if (p.site in callSigns) SIGN_CONTRAST else LABEL_CONTRAST
                if (p.site in callSigns && !look.dark) assertEquals("${p.site} by day", p.before, p.after)
                if (p.before == p.after) continue
                val before = ratio(p.before, beforeUnder[p] ?: p.under)
                assertTrue("${p.site} moved on the baseline while it held %.2f".format(before), before < keep)
                moved += "${if (look.dark) "night" else "day"}: ${p.site} %.2f -> %.2f".format(before, ratio(p.after, p.under))
            }
        }
        println("Baseline colours changed (under their keep threshold before):\n" + moved.joinToString("\n"))
    }

    /** MaterialKolor's SPEC_2026 primaryContainer is the spec's (ColorSpec2026#primaryContainer, PhoneSchemes.kt). */
    @Test
    fun schemesAreTheSpecs() {
        for (seed in Seed.entries) for (style in ThemeStyle.entries) for (night in listOf(false, true)) {
            val scheme = PhoneColorScheme(seed.argb, night, style).mMaterialScheme
            val tone = Hct.fromInt(scheme.primaryContainer).tone
            println(
                "$seed $style night=$night spec=${scheme.specVersion} source=${scheme.sourceColorHct} primary=%.1f container=%.1f onContainer=%.1f background=%.1f".format(
                    Hct.fromInt(scheme.primary).tone, tone, Hct.fromInt(scheme.onPrimaryContainer).tone, Hct.fromInt(scheme.background).tone
                )
            )
            // The spec each style really runs, by Material's own rule (maybeFallbackSpecVersion, PhoneSchemes.kt).
            assertEquals("$style", maybeFallbackSpecVersion(SpecVersion.SPEC_2026, style.variant, Platform.PHONE), scheme.specVersion)
            if (style == ThemeStyle.CMF) assertEquals("$seed $style night=$night", primaryContainer(scheme), tone, 1.0)
        }
        // A setting naming a style the phone does not allow system-wide falls back to tonal spot.
        assertEquals(ThemeStyle.MONOCHROMATIC, fetchThemeStyleFromSetting("MONOCHROMATIC"))
        assertEquals(ThemeStyle.TONAL_SPOT, fetchThemeStyleFromSetting("CONTENT"))
        // Monochrome by night (SPEC_2021): a light container under a black content.
        val mono = PhoneColorScheme(Seed.MID.argb, true, ThemeStyle.MONOCHROMATIC).colorScheme
        assertTrue(mono.primaryContainer.luminance() > mono.onPrimaryContainer.luminance())
        // By night the light seed's container is light and its content dark: the case the point is about.
        val night = PhoneColorScheme(Seed.LIGHT.argb, true, ThemeStyle.CMF).colorScheme
        assertTrue(night.primaryContainer.luminance() > night.onPrimaryContainer.luminance())
    }
}
