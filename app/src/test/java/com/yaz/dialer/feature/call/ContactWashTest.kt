package com.yaz.dialer.feature.call

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.ui.component.groundSide
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.Halo
import com.yaz.dialer.ui.theme.getColorRoles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A saved contact's call ground: the window's wash in the contact's colour (point 184).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/glass/Glass.kt#Halo
 * https://raw.githubusercontent.com/material-components/material-components-android/master/lib/java/com/google/android/material/color/MaterialColors.java#getColorRoles
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class ContactWashTest {

    private val colours = listOf(0xFF7B1FA2.toInt(), 0xFF0D47A1.toInt())

    // The window's wash as glassLookOf lays it: one halo at the top centre, 0.80 by day, 0.55 by night.
    private fun window(scheme: ColorScheme, dark: Boolean) = GlassLook(
        dark, scheme.background, listOf(Halo(0.5f, 0f, 1.2f, scheme.primaryContainer.copy(alpha = if (dark) 0.55f else 0.80f))),
        zoneTint = scheme.surfaceContainer, floatTint = scheme.surfaceContainerHigh, accentTint = scheme.primary
    )

    private val themes = listOf(lightColorScheme() to false, darkColorScheme() to true)

    @Test
    fun noGlassNoColourOrTheAccentKeepTheWindowsLook() {
        val (scheme, dark) = themes.first()
        val window = window(scheme, dark)
        assertEquals(null, contactWash(null, colours.first(), scheme))
        assertSame(window, contactWash(window, null, scheme))
        assertSame(window, contactWash(window, 0, scheme))
    }

    @Test
    fun theWashTakesTheContactsContainer() {
        themes.forEach { (scheme, dark) ->
            colours.forEach { colour ->
                val window = window(scheme, dark)
                val roles = getColorRoles(colour, !dark)
                val wash = groundSide(roles.accentContainer, roles.onAccentContainer, dark)
                val halos = contactWash(window, colour, scheme)!!.halos
                assertEquals(window.halos.size, halos.size)
                window.halos.zip(halos).forEach { (from, to) ->
                    assertEquals(wash.copy(alpha = from.color.alpha), to.color)
                    assertEquals(from.x, to.x, 0f)
                    assertEquals(from.y, to.y, 0f)
                    assertEquals(from.radius, to.radius, 0f)
                }
            }
        }
    }

    @Test
    fun theWordsReadOnTheWash() {
        val ratios = themes.flatMap { (scheme, dark) ->
            colours.map { colour ->
                val halo = contactWash(window(scheme, dark), colour, scheme)!!.halos.first().color
                val ground = ColorUtils.compositeColors(halo.toArgb(), scheme.background.toArgb())
                val ratio = ColorUtils.calculateContrast(scheme.onBackground.toArgb(), ground)
                println("contrast ${Integer.toHexString(colour)} ${if (dark) "night" else "day"} $ratio")
                Triple(Color(colour), dark, ratio)
            }
        }
        assertTrue(ratios.joinToString { "${it.first.toArgb().toUInt().toString(16)} dark=${it.second} ${it.third}" }, ratios.all { it.third >= 4.5 })
    }
}
