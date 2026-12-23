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

    private val picture = listOf(0xFFFF8F00.toInt(), 0xFF7B1FA2.toInt(), 0xFFC2185B.toInt())

    // The colour the wash takes from [colour], as theWashTakesTheContactsContainer reads it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/ContactWashTest.kt#theWashTakesTheContactsContainer
    private fun wash(scheme: ColorScheme, dark: Boolean, colour: Int): Color {
        val roles = getColorRoles(colour, !dark)
        return groundSide(roles.accentContainer, roles.onAccentContainer, dark)
    }

    // Point 193: a picture and no colour chosen, one halo each in the picture's colours, at the places the user chose.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/ContactWashTest.kt#theWashTakesTheContactsContainer
    @Test
    fun aPictureWithoutAColourTintsTheGround() {
        themes.forEach { (scheme, dark) ->
            val halos = contactWash(window(scheme, dark), null, scheme, picture)!!.halos
            assertEquals(picture.map { wash(scheme, dark, it).copy(alpha = 0.80f) }, halos.map { it.color })
            assertEquals(listOf(Triple(0.5f, 0f, 1.2f), Triple(1f, 0.34f, 1.0f), Triple(0f, 0.52f, 1.0f)), halos.map { Triple(it.x, it.y, it.radius) })
            val one = contactWash(window(scheme, dark), null, scheme, picture.take(1))!!.halos
            assertEquals(listOf(Triple(0.5f, 0f, 1.2f)), one.map { Triple(it.x, it.y, it.radius) })
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/ContactWashTest.kt#noGlassNoColourOrTheAccentKeepTheWindowsLook
    @Test
    fun thePictureWinsElseTheChosenColourStays() {
        themes.forEach { (scheme, dark) ->
            val window = window(scheme, dark)
            assertEquals(
                picture.map { wash(scheme, dark, it).copy(alpha = 0.80f) },
                contactWash(window, colours.first(), scheme, picture)!!.halos.map { it.color }
            )
            // No picture, or one that cannot be read (no colour of its own): as before.
            val chosen = contactWash(window, colours.first(), scheme, emptyList())!!.halos
            assertEquals(listOf(wash(scheme, dark, colours.first()).copy(alpha = window.halos.first().color.alpha)), chosen.map { it.color })
            assertSame(window, contactWash(window, null, scheme, emptyList()))
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/ContactWashTest.kt#theWashTakesTheContactsContainer
    @Test
    fun theTintsComeInFromThePlainGround() {
        themes.forEach { (scheme, dark) ->
            val window = window(scheme, dark)
            val start = contactWash(window, null, scheme, picture, 0f)!!.halos.map { it.color.alpha }
            assertEquals(listOf(window.halos.first().color.alpha, 0f, 0f, 0f), start)
            val half = contactWash(window, null, scheme, picture, 0.5f)!!.halos.map { it.color.alpha }
            assertEquals(window.halos.first().color.alpha / 2f, half.first(), 0.01f)
            half.drop(1).forEach { assertEquals(0.40f, it, 0.01f) }
        }
    }

    // Glass off (no window look): the tints are there on the scheme's own ground; without a picture, nothing as before.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/ContactWashTest.kt#noGlassNoColourOrTheAccentKeepTheWindowsLook
    @Test
    fun glassOffKeepsThePicturesTints() {
        themes.forEach { (scheme, dark) ->
            val look = contactWash(null, colours.first(), scheme, picture)!!
            assertEquals(scheme.background, look.ground)
            assertEquals(picture.map { wash(scheme, dark, it).copy(alpha = 0.80f) }, look.halos.map { it.color })
            assertEquals(null, contactWash(null, colours.first(), scheme, emptyList()))
        }
    }

    // Every colour alone and the three laid over one another where they meet, under the call's two text roles.
    @Test
    fun theWordsReadOnTheWash() {
        val hues = picture + colours + listOf(0xFFD32F2F, 0xFFFBC02D, 0xFF388E3C, 0xFF00BCD4, 0xFF808080, 0xFF000000, 0xFFFFFFFF).map { it.toInt() }
        val ratios = themes.flatMap { (scheme, dark) ->
            val grounds = hues.map { listOf(contactWash(window(scheme, dark), it, scheme)!!.halos.first().color) } +
                hues.windowed(3).map { three -> contactWash(null, null, scheme, three)!!.halos.map { it.color } }
            grounds.flatMap { halos ->
                val ground = halos.fold(scheme.background.toArgb()) { under, halo -> ColorUtils.compositeColors(halo.toArgb(), under) }
                listOf(scheme.onBackground, scheme.onSurfaceVariant).map { words ->
                    Triple(Color(ground), dark, ColorUtils.calculateContrast(words.toArgb(), ground))
                }
            }
        }
        val low = ratios.filter { it.third < 4.5 }
        assertTrue(low.joinToString { "${it.first.toArgb().toUInt().toString(16)} dark=${it.second} ${it.third}" }, low.isEmpty())
    }
}
