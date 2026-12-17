package com.yaz.dialer.screenshot

import android.provider.CallLog.Calls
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
import com.yaz.dialer.core.callstats.CallStatsDetails
import com.yaz.dialer.core.callstats.ContactInfo
import com.yaz.dialer.feature.callstats.ALL_TIME
import com.yaz.dialer.feature.callstats.CALL_TYPE_ALL
import com.yaz.dialer.feature.callstats.CallStatsScreen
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
 * The call statistics page (requests.md point 80) on fixed calls: phone and tablet, light and dark, the 200 % font with
 * a very long name, an Arabic name, a raw number and a call over an hour, the type pill's menu open, a number's details
 * and the empty page, `review_callstats_<state>_<device>_<light|dark>.png`. The capture is HelplinesScreenshotTest's:
 * Now in Android's captureForDevice inside the app's own frame (DialerTheme, the quiet glass look, the ground), Roborazzi's
 * captureScreenRoboImage so the dialog's and the menu's own windows are in the picture.
 * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
 * not ported: captureMultiTheme, generateDescription (Dialer's own scheme), extractSpecs (the qualifiers are written
 * out), DefaultTestDevices' foldable, checkRoboAccessibility (not in the shared catalogue, as ScreenshotBase says),
 * DeviceConfigurationOverride (DialerTheme takes darkTheme)
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CallStatsScreenshotTest : ScreenshotBase() {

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

    /** One number's statistics, its contact as the call log cached it ([name] null: none). */
    private fun number(
        number: String,
        name: String?,
        incoming: List<Long> = emptyList(),
        outgoing: List<Long> = emptyList(),
        missed: Int = 0,
        blocked: Int = 0,
        presentation: Int = Calls.PRESENTATION_ALLOWED,
        geocode: String? = null
    ): Pair<ContactInfo, CallStatsDetails> {
        val info = ContactInfo(name = name, type = if (name != null) 2 else 0, number = number)
        val details = CallStatsDetails(number, presentation, null, null, info, "FR", geocode, 0)
        incoming.forEach { details.addTimeOrMissed(Calls.INCOMING_TYPE, it) }
        outgoing.forEach { details.addTimeOrMissed(Calls.OUTGOING_TYPE, it) }
        repeat(missed) { details.addTimeOrMissed(Calls.MISSED_TYPE, 0) }
        repeat(blocked) { details.addTimeOrMissed(Calls.BLOCKED_TYPE, 0) }
        return info to details
    }

    // The tablet's people of many countries (YAZ's edge cases): a very long name with a call over an hour, an Arabic
    // name, a number that stays raw, a short code, a hidden number.
    private fun calls(): Map<ContactInfo, CallStatsDetails> = mapOf(
        number("+33612345678", "Marie-Christine Delacroix-Beaumont", incoming = listOf(3725, 410), outgoing = listOf(1500, 95), missed = 2),
        number("+33698765432", "Joëlle Martin", incoming = listOf(600), outgoing = listOf(1200, 300), missed = 1),
        number("+79161234567", "Valentina Ivanova", outgoing = listOf(420)),
        number("+213551234567", "محمد بن عبد الله", incoming = listOf(800, 120)),
        number("+14155550123", "Bob", incoming = listOf(95), missed = 3),
        number("0144556677889900", null, incoming = listOf(45), geocode = "France"),
        number("38600", null, blocked = 2),
        number("", null, missed = 2, presentation = Calls.PRESENTATION_RESTRICTED)
    )

    @Composable
    private fun Screen(
        calls: Map<ContactInfo, CallStatsDetails>? = calls(),
        initialDetails: Int? = null,
        initialMenu: Int? = null
    ) = CallStatsScreen(
        calls = calls,
        hasReadCallLogPermission = true,
        callTypeFilter = CALL_TYPE_ALL,
        accountFilter = null,
        accounts = emptyList(),
        period = ALL_TIME,
        filterFrom = -1,
        filterTo = -1,
        sortByDuration = true,
        contacts = emptyList(),
        onFilterChanged = { _, _ -> },
        onDateSet = {},
        onSortChanged = {},
        onAllow = {},
        initiateCall = {},
        initialDetails = initialDetails,
        initialMenu = initialMenu
    )

    @Test
    fun listPhoneLight() = captureForDevice("phone", phone, "callstats_list") { Screen() }

    @Test
    fun listPhoneDark() = captureForDevice("phone", phone, "callstats_list", darkMode = true) { Screen() }

    @Test
    fun listTabletLight() = captureForDevice("tablet", tablet, "callstats_list") { Screen() }

    @Test
    fun font200PhoneLight() = captureForDevice("phone", phone, "callstats_font200", fontScale = 2f) {
        // The edge cases alone, so the picture's height holds them: the longest name with a call over an hour, the
        // Arabic name, the raw number.
        val edge = setOf("+33612345678", "+213551234567", "0144556677889900")
        Screen(calls = calls().filterKeys { it.number in edge })
    }

    @Test
    fun typeMenuPhoneLight() = captureForDevice("phone", phone, "callstats_type_menu") { Screen(initialMenu = 0) }

    @Test
    fun detailsPhoneLight() = captureForDevice("phone", phone, "callstats_details") { Screen(initialDetails = 0) }

    @Test
    fun emptyPhoneLight() = captureForDevice("phone", phone, "callstats_empty") { Screen(calls = emptyMap()) }
}
