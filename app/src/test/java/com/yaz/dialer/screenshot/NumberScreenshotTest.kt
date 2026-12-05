package com.yaz.dialer.screenshot

import android.Manifest
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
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

    private fun page(name: String, number: String, plain: Boolean = false, edge: Boolean = false, interact: () -> Unit = {}) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            ReadableScroll { NumberScreen(number = number, onBack = {}, everyCall = log, contacts = Calls.people) }
        }
        if (edge) captureEdge(name, interact = interact, held = true, body = body) else capture(name, plain = plain, held = true, body = body)
    }

    // The page scrolled to its end, so the history's rows show. The page is a lazy list whose last items are not composed
    // until scrolled to, so Compose's performScrollToNode scrolls the list (its ScrollToIndex action) to the item that
    // holds the button, its animation running on the test clock, which it requires to advance by itself (it throws with
    // autoAdvance off); the clock is held again once the page rests (these two pages have no missed call ringing).
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Actions.kt#performScrollToNode
    private fun toHistory() {
        compose.mainClock.autoAdvance = true
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Delete this history"))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun longest() = page("number_long", Calls.LONG_NUMBER)

    @Test
    fun longestPlain() = page("number_long", Calls.LONG_NUMBER, plain = true)

    @Test
    fun longestEdge() = page("number_long", Calls.LONG_NUMBER, edge = true)

    // The longest name's history at 200 % and on a 360 dp phone: each kind and date whole, the dates in one column.
    @Test
    fun longestHistoryEdge() = page("number_long_history", Calls.LONG_NUMBER, edge = true, interact = ::toHistory)

    @Test
    fun arabic() = page("number_arabic", Calls.ARABIC_NUMBER)

    // The Arabic name at 200 % and on a 360 dp phone, its page and its history.
    @Test
    fun arabicEdge() = page("number_arabic", Calls.ARABIC_NUMBER, edge = true)

    @Test
    fun arabicHistoryEdge() = page("number_arabic_history", Calls.ARABIC_NUMBER, edge = true, interact = ::toHistory)

    @Test
    fun hidden() = page("number_hidden", "")

    @Test
    fun sales() = page("number_sales", Calls.SALES_NUMBER)
}
