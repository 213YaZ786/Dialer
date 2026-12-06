package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.screenshot.ScreenshotBase
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md point 27, the dialpad and a hardware keyboard: the digits take the focus when the dialpad shows
 * (LineageOS's onHiddenChanged), so the keyboard's digits, *, # and + reach the DigitsEditText's onKeyDown and its
 * UnicodeDialerKeyListener; Enter places the call (onKey, handleDialButtonPressed) once for its down and its up. The
 * keys go through the activity's window, as Android dispatches a keyboard's keys; the call is read from Robolectric's
 * ShadowTelecomManager.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onHiddenChanged
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onKey
 * The dialpad drawn and its digits found as DialpadPasteTest's.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class DialpadKeysTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
    }

    private fun dialpad() {
        compose.setContent {
            DialerTheme(darkTheme = false, dynamicColor = false) {
                DialpadScreen(initial = "", onClose = {}, entries = emptyList(), calls = emptyList())
            }
        }
        compose.waitForIdle()
    }

    private fun digits(): DigitsEditText = find(compose.activity.window.decorView) ?: error("No digits shown")

    private fun find(view: View): DigitsEditText? = when (view) {
        is DigitsEditText -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    /** A keyboard's key pressed and let go, through the activity's window. */
    private fun press(keyCode: Int) {
        compose.runOnUiThread {
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        compose.waitForIdle()
    }

    private val telecom: TelecomManager get() = compose.activity.getSystemService(TelecomManager::class.java)

    @Test
    fun theDigitsHaveTheFocus() {
        dialpad()
        assertTrue(digits().isFocused)
    }

    @Test
    fun aKeyboardTypesTheDigits() {
        dialpad()
        listOf(
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_1,
            KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_STAR, KeyEvent.KEYCODE_POUND, KeyEvent.KEYCODE_0
        ).forEach(::press)
        assertEquals("+33612*#0", PhoneNumberUtils.stripSeparators(digits().text.toString()))
    }

    @Test
    fun enterPlacesTheCallOnce() {
        dialpad()
        listOf(
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3,
            KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_8
        ).forEach(::press)
        press(KeyEvent.KEYCODE_ENTER)
        val placed = shadowOf(telecom).allOutgoingCalls
        assertEquals(1, placed.size)
        assertEquals("0612345678", placed.single().address.schemeSpecificPart)
    }
}
