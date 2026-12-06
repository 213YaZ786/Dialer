package com.yaz.dialer.feature.dialpad

import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Requests.md point 17, redial: the call button pressed with no digits puts the last number dialled in them, the
 * cursor at their end, and a second press calls it; with none, or before the query is back, or without the call
 * log's permission, it refuses; typed digits are called as before. The steps of LineageOS Dialer's DialpadFragment
 * (Apache-2.0) the dialpad's LastNumberDialed ports, each locked here: handleDialButtonPressed, its
 * handleDialButtonClickWithEmptyDigits, queryLastOutgoingCall (the number freed first, the permission checked) and
 * onPause's freeing.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonPressed
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonClickWithEmptyDigits
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#queryLastOutgoingCall
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class LastNumberDialedTest {

    // What the button did: the numbers called, and each refusal (the screen's haptics.reject).
    private val placed = mutableListOf<String>()
    private var refused = 0

    private fun press(redial: LastNumberDialed, digits: EditText) =
        redial.handleDialButtonPressed(digits, call = { placed += it }, playTone = { refused++ })

    // The digits as the model's onCreateView sets them up: Android's EditText with UnicodeDialerKeyListener.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onCreateView
    private fun editText(text: String = ""): EditText =
        EditText(ApplicationProvider.getApplicationContext()).apply {
            keyListener = UnicodeDialerKeyListener.INSTANCE
            setText(text)
        }

    private fun queried(lastOutgoingCall: String, allowed: Boolean = true): LastNumberDialed {
        val redial = LastNumberDialed(hasCallLogReadPermissions = { allowed }, getLastOutgoingCall = { lastOutgoingCall })
        runBlocking { redial.queryLastOutgoingCall() }
        return redial
    }

    @Test
    fun theLastNumberFillsTheDigitsWithTheCursorAtTheirEndThenASecondPressCallsIt() {
        val redial = queried("+33612345678")
        val digits = editText()

        press(redial, digits)
        assertEquals("+33612345678", digits.text.toString())
        assertEquals("+33612345678".length, digits.selectionStart)
        assertEquals("+33612345678".length, digits.selectionEnd)
        assertTrue(placed.isEmpty())
        assertEquals(0, refused)

        press(redial, digits)
        assertEquals(listOf("+33612345678"), placed)
        assertEquals(0, refused)
    }

    @Test
    fun noLastNumberRefuses() {
        val redial = queried("")
        val digits = editText()

        press(redial, digits)
        assertEquals("", digits.text.toString())
        assertTrue(placed.isEmpty())
        assertEquals(1, refused)
    }

    @Test
    fun beforeTheQueryIsBackItRefuses() {
        val redial = LastNumberDialed(hasCallLogReadPermissions = { true }, getLastOutgoingCall = { "+33612345678" })
        val digits = editText()

        press(redial, digits)
        assertEquals("", digits.text.toString())
        assertEquals(1, refused)
    }

    @Test
    fun withoutTheCallLogPermissionNothingIsReadAndItRefuses() {
        var read = false
        val redial = LastNumberDialed(hasCallLogReadPermissions = { false }, getLastOutgoingCall = { read = true; "+33612345678" })
        runBlocking { redial.queryLastOutgoingCall() }
        val digits = editText()

        press(redial, digits)
        assertFalse(read)
        assertEquals("", digits.text.toString())
        assertEquals(1, refused)
    }

    @Test
    fun aFailedReadLeavesNoNumber() {
        val redial = LastNumberDialed(hasCallLogReadPermissions = { true }, getLastOutgoingCall = { throw SecurityException() })
        runBlocking { redial.queryLastOutgoingCall() }

        press(redial, editText())
        assertEquals(1, refused)
    }

    @Test
    fun theNumberIsFreedWhenTheDialpadLeavesAndBeforeEachQuery() {
        var allowed = true
        val redial = LastNumberDialed(hasCallLogReadPermissions = { allowed }, getLastOutgoingCall = { "+33612345678" })
        runBlocking { redial.queryLastOutgoingCall() }
        assertEquals("+33612345678", redial.lastNumberDialed)

        // The dialpad leaves (onPause).
        redial.clear()
        assertEquals("", redial.lastNumberDialed)

        // Shown again, then the permission taken back: the next query frees the old number before it checks.
        runBlocking { redial.queryLastOutgoingCall() }
        assertEquals("+33612345678", redial.lastNumberDialed)
        allowed = false
        runBlocking { redial.queryLastOutgoingCall() }
        assertEquals("", redial.lastNumberDialed)

        press(redial, editText())
        assertEquals(1, refused)
    }

    @Test
    fun typedDigitsAreCalledAsBefore() {
        val redial = queried("+33612345678")
        val digits = editText("0697541234")

        press(redial, digits)
        assertEquals(listOf("0697541234"), placed)
        assertEquals("0697541234", digits.text.toString())
        assertEquals(0, refused)
    }
}
