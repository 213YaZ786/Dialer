package com.yaz.dialer.screenshot

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dialpad, drawn by the app's own DialpadScreen over Calls' fixed people and calls (its `entries` and `calls`):
 * empty as it opens, then with digits typed that match a saved name and a recent number. Written as Frontr's
 * SettingsScreenshotTest draws the real screen
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadScreenshotTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
    }

    private fun pad(name: String, typed: String, plain: Boolean = false, edge: Boolean = false) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            DialpadScreen(initial = typed, onClose = {}, entries = Calls.people, calls = log)
        }
        if (edge) captureEdge(name, body = body) else capture(name, plain = plain, body = body)
    }

    @Test
    fun empty() = pad("dialpad", "")

    @Test
    fun emptyPlain() = pad("dialpad", "", plain = true)

    // "56" spells "Jo" (J on 5, o on 6): Joëlle Martin by her name, and the numbers holding 56.
    @Test
    fun typed() = pad("dialpad_typed", "56")

    @Test
    fun typedEdge() = pad("dialpad_typed", "56", edge = true)

    // A code longer than the width holds at 24 sp: the digits shrink to LineageOS's minimum, then their start is cut
    // and their end stays in view, as ResizingTextEditText
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/widget/ResizingTextEditText.java#onTextChanged
    @Test
    fun long() = pad("dialpad_long", "*#*#4636#*#*0612345678901")

    @Test
    fun longEdge() = pad("dialpad_long", "*#*#4636#*#*0612345678901", edge = true)

    // An emergency number: "Emergency call" in red in the line the place holds otherwise, the number where it was.
    @Test
    fun emergency() = pad("dialpad_emergency", "112")
}
