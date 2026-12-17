package com.yaz.dialer.screenshot

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.core.helplines.Item
import com.yaz.dialer.feature.helplines.HelplinesScreen
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import com.yaz.dialer.ui.component.LocalLeftHanded
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The helplines page (requests.md point 75) on fixed helplines of LineageOS's list: phone and tablet, light and dark,
 * the 200 % font with the longest, an Arabic, a nameless and a numberless helpline, the details dialog and the empty
 * page, `review_helplines_<state>_<device>_<light|dark>.png`. The capture is Now in Android's captureMultiDevice and
 * captureForDevice, inside the app's own frame (DialerTheme, the quiet glass look, the ground) as ScreenshotBase's;
 * Roborazzi's captureScreenRoboImage, so the dialog's own window is in the picture.
 * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
 * not ported: captureMultiTheme, generateDescription (Dialer's own scheme), extractSpecs (the qualifiers are written
 * out), DefaultTestDevices' foldable, checkRoboAccessibility (not in the shared catalogue, as ScreenshotBase says),
 * DeviceConfigurationOverride (DialerTheme takes darkTheme)
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class HelplinesScreenshotTest : ScreenshotBase() {

    private val phone = "w411dp-h914dp-420dpi"
    private val tablet = "w1280dp-h800dp-320dpi"

    // Now in Android's DefaultRoborazziOptions.
    private val defaultRoborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    private fun captureForDevice(
        deviceName: String,
        deviceSpec: String,
        screenshotName: String,
        darkMode: Boolean = false,
        fontScale: Float = 1f,
        body: @Composable () -> Unit
    ) {
        // Set qualifiers from specs
        RuntimeEnvironment.setQualifiers(deviceSpec)
        val savedFontScale = RuntimeEnvironment.getFontScale()
        RuntimeEnvironment.setFontScale(fontScale)
        try {
            compose.activity.setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    DialerTheme(darkTheme = darkMode, dynamicColor = false) {
                        val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                        CompositionLocalProvider(
                            LocalGlass provides look,
                            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                            LocalLeftHanded provides settings.current.leftHanded
                        ) {
                            Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                                body()
                            }
                        }
                    }
                }
            }
            compose.waitForIdle()
            val darkModeDesc = if (darkMode) "dark" else "light"
            captureScreenRoboImage(
                "src/test/screenshots/review_${screenshotName}_${deviceName}_$darkModeDesc.png",
                roborazziOptions = defaultRoborazziOptions
            )
        } finally {
            RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // Helplines of LineageOS's sensitive_pn.xml (France, the Netherlands, Germany, Jordan), named by the app's own
    // HelplineUtils as LoadHelplinesTask names them, sorted by name.
    private fun helplines(edge: Boolean = false): List<HelplineItem> {
        val res = compose.activity.resources
        val items = buildList {
            add(Item("119", "Child Helpline International", "children"))
            add(Item("3919"))
            add(Item("113", "National Suicide Prevention Hotline", "suicide", null, "Stichting 113 Zelfmoordpreventie", "https://www.113.nl/"))
            add(Item("116111", "European Helpline for Children and Adolescents", "adolescents|children|teenagers", null, "De Kindertelefoon", "https://www.kindertelefoon.nl/"))
            add(Item("08001110111", "European Emotional Support", "emotional support|suicide", "german", "Telefonseelsorge", "https://www.telefonseelsorge.de/"))
            if (edge) {
                add(Item("1564", "National Emotional Support and Suicide Prevention Helpline", "emotional support|suicide", "english|arabic|french"))
                add(Item("110", "خط نجدة الطفل الوطني", "children|family", "arabic"))
                add(Item("", "Online chat"))
                add(Item(""))
            }
        }
        return items.map { HelplineItem(res, it, "") }.sortedBy { it.name }
    }

    @Test
    fun listPhoneLight() = captureForDevice("phone", phone, "helplines_list") {
        HelplinesScreen(helplines(), initiateCall = {})
    }

    @Test
    fun listPhoneDark() = captureForDevice("phone", phone, "helplines_list", darkMode = true) {
        HelplinesScreen(helplines(), initiateCall = {})
    }

    @Test
    fun listTabletLight() = captureForDevice("tablet", tablet, "helplines_list") {
        HelplinesScreen(helplines(edge = true), initiateCall = {})
    }

    @Test
    fun font200PhoneLight() = captureForDevice("phone", phone, "helplines_font200", fontScale = 2f) {
        // The edge cases first, so the picture's height holds them: the longest name, the Arabic one, the numberless,
        // the nameless and numberless (Unknown organization), the nameless (its number).
        val order = listOf("1564", "110", "", "3919")
        HelplinesScreen(helplines(edge = true).filter { it.item.number in order }.sortedBy { order.indexOf(it.item.number) }, initiateCall = {})
    }

    @Test
    fun detailsPhoneLight() = captureForDevice("phone", phone, "helplines_details") {
        val list = helplines()
        HelplinesScreen(list, initiateCall = {}, initialDetails = list.first { it.item.number == "116111" })
    }

    @Test
    fun emptyPhoneLight() = captureForDevice("phone", phone, "helplines_empty") {
        HelplinesScreen(emptyList(), initiateCall = {})
    }
}
