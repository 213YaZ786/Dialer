package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.BlockedNumberContract
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.recents.NumberScreen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A number's page, drawn by the app's own NumberScreen over Calls' fixed calls and people (its `everyCall` and
 * `contacts`): the longest name with a call over an hour, an Arabic name, a hidden number, and a blocked sales call.
 * Written as Frontr's SettingsScreenshotTest draws the real screen
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * bare, as DialerApp's number route draws it in the NavHost (no ReadableScroll: only the Settings route has one), in
 * ScreenshotBase's frame, MainActivity's DialerSurface, as TabsScreenshotTest draws MainTabs. The clock is held: a missed
 * call not seen yet rings for ever.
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

    private fun page(
        name: String,
        number: String,
        plain: Boolean = false,
        edge: Boolean = false,
        calls: (List<com.yaz.dialer.core.calllog.CallEntry>) -> List<com.yaz.dialer.core.calllog.CallEntry> = { it },
        interact: () -> Unit = {}
    ) {
        val log = calls(Calls.log(compose.activity.packageName))
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            NumberScreen(number = number, onBack = {}, onDial = {}, everyCall = log, contacts = Calls.people)
        }
        // The page's place line (worked out on Dispatchers.Default) and its contact's colour and photo (Dispatchers.IO)
        // waited for before the settle that draws them (ScreenshotBase's offMainDone), as swapMidpoint waits before its
        // frames. No frame and no node asked here: either idles the main looper or moves the clock, and the pictures
        // were recorded without.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint
        val shown = {
            offMainDone("The number page's place, colour and photo")
            interact()
        }
        if (edge) captureEdge(name, interact = shown, held = true, body = body) else capture(name, interact = shown, plain = plain, held = true, body = body)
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

    // The history with an encrypted call (requests.md point 65): the latest call of the longest name over the messaging
    // app's encrypted line, its row's glyph carrying the lock a Recents card puts on its face. The history page as
    // longestHistoryEdge draws it, scrolled by toHistory, on the phone and tablet by day and night.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/NumberScreenshotTest.kt#longestHistoryEdge
    @Test
    fun encryptedHistory() = page(
        "number_encrypted_history", Calls.LONG_NUMBER,
        calls = { log -> log.map { if (it.id == 1L) it.copy(encrypted = true) else it } },
        interact = ::toHistory
    )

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

    // A number the user blocked (requests.md point 10): the header as the model's, name, number and network only, the
    // block state said by the Unblock tile in red. Android answers BlockedNumberContract.canCurrentUserBlockNumbers and
    // isBlocked through its provider's call() ("can_current_user_block_numbers" with "can_block", "is_blocked" with
    // "blocked"); a provider of the test answers both on that authority, as CallScreenshotTest sets up its contacts.
    // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/provider/BlockedNumberContract.java
    @Test
    fun blocked() {
        Robolectric.buildContentProvider(TestBlocked::class.java).create(BlockedNumberContract.AUTHORITY)
        page("number_blocked", Calls.LONG_NUMBER)
    }

    /** Every number blocked, and the user allowed to block. */
    class TestBlocked : ContentProvider() {
        override fun onCreate() = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle = Bundle().apply {
            putBoolean("can_block", true)
            putBoolean("blocked", true)
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }
}
