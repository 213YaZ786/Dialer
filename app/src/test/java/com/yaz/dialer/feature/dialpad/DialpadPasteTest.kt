package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.net.Uri
import android.telephony.PhoneNumberUtils
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.screenshot.ScreenshotBase
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md point 32: the dialpad's digits are LineageOS's DigitsEditText, Android's real EditText, driven here
 * through the dialpad's own screen. Paste is run as Android's text toolbar runs it, TextView's
 * onTextContextMenuItem(android.R.id.paste), the way frameworks/base's TextViewTest runs Copy and Cut on a real
 * TextView; what goes in is filtered by the model's UnicodeDialerKeyListener alone. The long press on the digits is
 * left to Android (the model's onLongClick returns false), the keys and Delete act at the cursor (keyPressed's
 * KeyEvent), and the Paste pill shows for text on the clipboard only.
 * https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/tests/coretests/src/android/widget/TextViewTest.java#testCopyShouldNotThrowException
 * The digits' grouping (DialerPhoneNumberFormattingTextWatcher) is made off the main thread and may be added after the
 * screen settles: a number it groups is compared without its separators, and the texts edited at a cursor hold a
 * pause, which keeps them ungrouped. The screen is ScreenshotBase's phone, so the call row with Delete is in the window.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class DialpadPasteTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
    }

    // The dialpad as the app shows it, with no people and no calls.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/tests/coretests/src/android/widget/TextViewTest.java#testCopyShouldNotThrowException
    private fun dialpad(initial: String = "") {
        compose.setContent {
            DialerTheme(darkTheme = false, dynamicColor = false) {
                DialpadScreen(initial = initial, onClose = {}, entries = emptyList(), calls = emptyList())
            }
        }
        compose.waitForIdle()
    }

    // The digits widget, found among the activity's views (AndroidView holds it inside the Compose view), as the
    // model's getDigitsWidget gives it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#getDigitsWidget
    private fun digits(): DigitsEditText = find(compose.activity.window.decorView) ?: error("No digits shown")

    private fun find(view: View): DigitsEditText? = when (view) {
        is DigitsEditText -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private val clipboard: ClipboardManager get() = compose.activity.getSystemService(ClipboardManager::class.java)

    // Android's Paste, as TextViewTest runs a text toolbar item: onTextContextMenuItem on the real TextView.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/tests/coretests/src/android/widget/TextViewTest.java#testCutShouldNotThrowException
    private fun paste(text: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        compose.runOnUiThread { digits().onTextContextMenuItem(android.R.id.paste) }
        compose.waitForIdle()
    }

    // Digits already there and the cursor placed, as a tap places it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonClickWithEmptyDigits
    private fun typed(text: String, cursor: Int) {
        compose.runOnUiThread {
            digits().setText(text)
            digits().setSelection(cursor)
        }
        compose.waitForIdle()
    }

    private fun text(): String = digits().text.toString()

    // A number goes in whole; the screen's number follows (Delete shows).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
    @Test
    fun pastedNumberGoesIn() {
        dialpad()
        paste("0612345678")
        assertEquals("0612345678", PhoneNumberUtils.stripSeparators(text()))
        compose.onNode(hasContentDescription("Delete")).assertExists()
    }

    // A number copied with its spaces keeps them: DialerKeyListener accepts the space, and the grouping stops once a
    // separator comes in.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
    @Test
    fun pastedSpacedNumberKeepsItsSpaces() {
        dialpad()
        paste("+33 6 12 34 56 78")
        assertEquals("+33 6 12 34 56 78", text())
    }

    // Letters and a number: the letters become the digits of their keys, what DialerKeyListener refuses (the colon)
    // goes, as the model does.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
    @Test
    fun pastedLettersBecomeTheirKeys() {
        dialpad()
        paste("Tel: +33 6 12 34 56 78")
        assertEquals("835 +33 6 12 34 56 78", text())
    }

    // Pauses, digits and a pound sign go in as they are.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
    @Test
    fun pastedPausesStay() {
        dialpad()
        paste(",,123#")
        assertEquals(",,123#", text())
    }

    // Arabic-Indic digits become ASCII digits.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
    @Test
    fun pastedUnicodeDigits() {
        dialpad()
        paste("١٢٣")
        assertEquals("123", PhoneNumberUtils.stripSeparators(text()))
    }

    // Pasted at a cursor in the middle: in its place, the rest kept.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#canPasteAsPlainText
    @Test
    fun pastedAtTheCursor() {
        dialpad()
        typed("0612,,34", 4)
        paste("99")
        assertEquals("061299,,34", text())
    }

    // The Paste pill pastes through the same onTextContextMenuItem.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#canPasteAsPlainText
    @Test
    fun pillPastes() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "0612345678"))
        dialpad()
        compose.onNodeWithText("Paste").performClick()
        compose.waitForIdle()
        assertEquals("0612345678", PhoneNumberUtils.stripSeparators(text()))
    }

    // The long press on the digits is not ours: the model's onLongClick shows the cursor and returns false, so
    // Android's own long press (its text toolbar) goes on, empty or not.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
    @Test
    fun longPressOnNoDigitsIsLeftToAndroid() {
        dialpad()
        val digits = digits()
        assertTrue(digits.isLongClickable)
        assertFalse(shadowOf(digits).onLongClickListener.onLongClick(digits))
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
    @Test
    fun longPressOnDigitsShowsTheCursorAndIsLeftToAndroid() {
        dialpad("0612345678")
        val digits = digits()
        assertFalse(digits.isCursorVisible)
        assertFalse(shadowOf(digits).onLongClickListener.onLongClick(digits))
        assertTrue(digits.isCursorVisible)
    }

    // A key goes in at the cursor: keyPressed hands its KeyEvent to the digits.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#keyPressed
    @Test
    fun keyGoesInAtTheCursor() {
        dialpad()
        typed("0612,,34", 2)
        compose.onNode(hasContentDescription("9")).performTouchInput { click() }
        compose.waitForIdle()
        assertEquals("06912,,34", text())
    }

    // Delete takes the digit before the cursor (KEYCODE_DEL); held, it clears the digits.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onClick
    @Test
    fun deleteTakesTheDigitBeforeTheCursor() {
        dialpad()
        typed("0612,,34", 4)
        compose.onNode(hasContentDescription("Delete")).performTouchInput { click() }
        compose.waitForIdle()
        assertEquals("061,,34", text())

        compose.onNode(hasContentDescription("Delete")).performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals("", text())
    }

    // The pill's condition: a text clip (plain or HTML) shows it; an image, or nothing, hides it, the change of clip
    // read by the screen's listener.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#canPasteAsPlainText
    @Test
    fun pillShowsForTextOnly() {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "0612345678"))
        assertTrue(canPasteAsPlainText(clipboard))
        dialpad()
        assertEquals(1, compose.onAllNodesWithText("Paste").fetchSemanticsNodes().size)

        clipboard.setPrimaryClip(ClipData.newHtmlText("", "0612345678", "<b>0612345678</b>"))
        assertTrue(canPasteAsPlainText(clipboard))

        clipboard.setPrimaryClip(
            ClipData(ClipDescription("", arrayOf("image/png")), ClipData.Item(Uri.parse("content://media/external/images/media/1")))
        )
        assertFalse(canPasteAsPlainText(clipboard))
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText("Paste").fetchSemanticsNodes().size)

        clipboard.clearPrimaryClip()
        assertFalse(canPasteAsPlainText(clipboard))
    }
}
