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
}
