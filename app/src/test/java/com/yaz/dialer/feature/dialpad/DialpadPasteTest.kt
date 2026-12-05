package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.screenshot.ScreenshotBase
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The dialpad's digits take a pasted number, filtered, and a key at the cursor. Written as androidx's
 * BasicTextFieldSemanticsTest pastes into a text field: the paste semantics action, then the field's untransformed
 * text (InputText) read from its semantics, here through the dialpad's own screen and Robolectric's clipboard.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/androidDeviceTest/kotlin/androidx/compose/foundation/text/input/BasicTextFieldSemanticsTest.kt#semantics_paste
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/androidDeviceTest/kotlin/androidx/compose/foundation/text/input/BasicTextFieldSemanticsTest.kt#assertInputTextEquals
 * not ported: semantics_paste (its FakeClipboard and own TextFieldState; its steps are paste below)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadPasteTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
    }

    private fun dialpad(initial: String = "") {
        compose.setContent {
            DialerTheme(darkTheme = false, dynamicColor = false) {
                DialpadScreen(initial = initial, onClose = {}, entries = emptyList(), calls = emptyList())
            }
        }
        compose.waitForIdle()
    }

    // The digits: the screen's one field that takes text.
    private fun digits(): SemanticsNodeInteraction = compose.onNode(hasSetTextAction())

    private fun paste(text: String) {
        compose.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text))
        digits().performSemanticsAction(SemanticsActions.PasteText)
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.assertInputTextEquals(value: String): SemanticsNodeInteraction =
        assert(
            SemanticsMatcher("${SemanticsProperties.InputText.name} = '$value'") {
                it.config.getOrNull(SemanticsProperties.InputText)?.text.equals(value)
            }
        )

    // A number copied with its label and its words: its digits and its + alone go in.
    @Test
    fun pastedLabelKeepsTheNumber() {
        dialpad()
        paste("Tel: +33 6 12 34 56 78 (mobile)")
        digits().assertInputTextEquals("+33612345678")
    }

    // Arabic-Indic digits become ASCII digits.
    @Test
    fun pastedUnicodeDigits() {
        dialpad()
        paste("١٢٣")
        digits().assertInputTextEquals("123")
    }

    // A vanity number: its letters become the digits of their keys.
    @Test
    fun pastedVanityNumber() {
        dialpad()
        paste("1-800-FLOWERS")
        digits().assertInputTextEquals("18003569377")
    }

    // The cursor placed after "06": a 9 typed on the keys goes in there, not at the end.
    @Test
    fun keyGoesInAtTheCursor() {
        dialpad("0612345678")
        digits().performSemanticsAction(SemanticsActions.SetSelection) { it(2, 2, true) }
        compose.onNode(hasContentDescription("9")).performTouchInput { click() }
        compose.waitForIdle()
        digits().assertInputTextEquals("06912345678")
    }
}
