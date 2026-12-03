package com.yaz.dialer.screenshot

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.navigation.ReadableScroll
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A number's page, drawn by the app's own NumberScreen over Calls' fixed calls and people (its `everyCall` and
 * `contacts`): the longest name with a call over an hour, an Arabic name, a hidden number, and a blocked sales call.
 * Written as Frontr's SettingsScreenshotTest draws the real screen
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * inside ReadableScroll, as DialerApp's number route sits in the NavHost. The clock is held: a missed call not seen
 * yet rings for ever.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class NumberScreenshotTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    private fun page(name: String, number: String, plain: Boolean = false, edge: Boolean = false) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            ReadableScroll { NumberScreen(number = number, onBack = {}, everyCall = log, contacts = Calls.people) }
        }
        if (edge) captureEdge(name, held = true, body = body) else capture(name, plain = plain, held = true, body = body)
    }

    @Test
    fun longest() = page("number_long", Calls.LONG_NUMBER)

    @Test
    fun longestPlain() = page("number_long", Calls.LONG_NUMBER, plain = true)

    @Test
    fun longestEdge() = page("number_long", Calls.LONG_NUMBER, edge = true)

    @Test
    fun arabic() = page("number_arabic", Calls.ARABIC_NUMBER)

    @Test
    fun hidden() = page("number_hidden", "")

    @Test
    fun sales() = page("number_sales", Calls.SALES_NUMBER)
}
