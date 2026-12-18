package com.yaz.dialer.screenshot

import android.Manifest
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.dialpad.DigitsEditText
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.GlassKey
import com.yaz.dialer.ui.component.GlassKeypad
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 96, 101 and 102, each behaviour proved on its attribute, drawn on the app's own composables as
 * TabsFirstFrameTest draws a tab (its allowAndSeen and firstFrame's frame): the dialpad's list under the status bar with
 * no call (fragment_search.xml's RecyclerView), a touch on it sliding the dialpad down or closing it
 * (MainSearchController.onSearchListTouch, NewSearchFragment.onTouch), the round button bringing the keys back
 * (showDialpad), Back sliding the dialpad down before closing it (onBackPressed), a contact's name on the row drawn
 * uppermost (SearchContactViewHolder.shouldShowPhoto), a key's TalkBack click, two fingers and the press drawn
 * (DialpadKeyButton.simulateClickForAccessibility and setPressed, DialpadFragment.onPressed).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * not ported: firstFrame's header and row checks and its pictures, headerBottom, firstRowTop, check (platform: each
 * point's own attribute is asserted here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadBehaviourTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE
        )
    }

    // The status bar's bottom as the frame reads it, in px.
    private var statusBarBottom = -1

    // firstFrame's frame: the app's theme, look and ground around [body].
    private fun firstFrame(body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    statusBarBottom = WindowInsets.statusBars.getTop(LocalDensity.current)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides false
                    ) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { body() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun pad(typed: String, entries: List<PhoneEntry> = Calls.people, onClose: () -> Unit = {}) {
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = typed, onClose = onClose, entries = entries, calls = log) }
    }

    private fun tabs() {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        firstFrame {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
        }
    }

    // The digits as the model's DigitsEditText holds them (the view inside the AndroidView), digits only; none shown, null.
    private fun digits(): String? {
        fun find(view: View): DigitsEditText? = when (view) {
            is DigitsEditText -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
            else -> null
        }
        return find(compose.activity.window.decorView)?.text?.filter { it.isDigit() }?.toString()
    }

    private fun key(digit: Char) = hasContentDescription(digit.toString()) and hasClickAction()
    private val list = hasScrollToIndexAction()
    private val roundButton = hasContentDescription("Dialpad") and hasClickAction()
    private val mainButton = hasContentDescription("Dialpad")

    // A touch down on the list and its cancel: the model's onTouch sees the down; no row takes a click.
    private fun touchList() {
        compose.onNode(list).performTouchInput {
            down(androidx.compose.ui.geometry.Offset(centerX, top + 24.dp.toPx()))
            cancel()
        }
        compose.waitForIdle()
    }

    // ---- Point 96.

    @Test
    fun listStartsUnderStatusBar() {
        pad("56")
        val top = compose.onNode(list).fetchSemanticsNode().boundsInRoot.top
        assertEquals("the list starts at $top, the status bar ends at $statusBarBottom", statusBarBottom.toFloat(), top, 0.5f)
    }

    @Test
    fun touchWithDigitsSlidesKeysDown() {
        pad("56")
        compose.onAllNodes(key('5')).assertCountEquals(1)
        touchList()
        compose.onAllNodes(key('5')).assertCountEquals(0)
        assertEquals("56", digits())
        compose.onAllNodes(roundButton).assertCountEquals(1)
        compose.onNode(roundButton).performClick()
        compose.waitForIdle()
        compose.onAllNodes(key('5')).assertCountEquals(1)
        compose.onAllNodes(roundButton).assertCountEquals(0)
        assertEquals("56", digits())
    }

    // Point 178: keys down, the digits' line keeps its Delete; erasing the last digit brings the keys back (the model's
    // FAB calls showDialpad, the divergence is said in DialpadScreen's afterTextChanged).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#showDialpad
    @Test
    fun eraseLastDigitWithKeysDownBringsKeysBack() {
        pad("5")
        touchList()
        compose.onAllNodes(key('5')).assertCountEquals(0)
        compose.onAllNodes(roundButton).assertCountEquals(1)
        compose.onNode(hasContentDescription("Delete") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("", digits())
        compose.onAllNodes(key('5')).assertCountEquals(1)
        compose.onAllNodes(roundButton).assertCountEquals(0)
    }

    @Test
    fun touchWithoutDigitsCloses() {
        var closed = false
        pad("", onClose = { closed = true })
        // No hint on an empty dialpad (point 118): the touch lands on the empty room the list stands in, above the keys.
        compose.onRoot().performTouchInput {
            down(androidx.compose.ui.geometry.Offset(centerX, height * 0.2f))
            cancel()
        }
        compose.waitForIdle()
        assertTrue("a touch on the empty list did not close the dialpad", closed)
    }

    // ---- Point 101.

    @Test
    fun backSlidesDownThenCloses() {
        tabs()
        // The main screen's button takes its tap by its own gesture (no click action: a long press moves it).
        compose.onNode(mainButton).performClick()
        compose.waitForIdle()
        compose.onNode(key('5')).performClick()
        compose.onNode(key('6')).performClick()
        compose.waitForIdle()
        assertEquals("56", digits())
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        // Keys down, digits kept, the dialpad still open (its three dots shown).
        compose.onAllNodes(key('5')).assertCountEquals(0)
        assertEquals("56", digits())
        compose.onAllNodes(hasContentDescription("More options")).assertCountEquals(1)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        // Closed.
        compose.onAllNodes(hasContentDescription("More options")).assertCountEquals(0)
        // Cleared: opened again, it shows no digits and its keys.
        compose.onNode(mainButton).performClick()
        compose.waitForIdle()
        assertEquals("", digits())
        compose.onAllNodes(key('5')).assertCountEquals(1)
    }

    @Test
    fun nameOnTheRowDrawnAbove() {
        val name = "Valentina Ivanova"
        val numbers = listOf("+33612345678", "+33698764321")
        val entries = numbers.map {
            PhoneEntry(contactId = 7L, name = name, number = it, digits = T9.clean(it), photo = null, starred = false)
        }
        // VALE on the keys.
        pad("8253", entries = entries)
        compose.onAllNodesWithText(name, useUnmergedTree = true).assertCountEquals(1)
        val nameTop = compose.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val numberTops = listOf("5678", "4321").map { tail ->
            val shown = SemanticsMatcher("number ending $tail") { node ->
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                    .any { text -> text.text.filter { it.isDigit() }.endsWith(tail) }
            }
            compose.onAllNodes(shown, useUnmergedTree = true).fetchSemanticsNodes().minOf { it.boundsInRoot.top }
        }
        assertTrue("the name at $nameTop is not on the uppermost row $numberTops", nameTop < numberTops.min())
    }

    // ---- Point 102.

    private fun keypad(log: MutableList<String>, longPress: (Char) -> Boolean = { false }) {
        firstFrame {
            GlassKeypad(
                onPress = { log += "press $it" },
                onRelease = { log += "release" },
                onLongPress = { log += "long $it"; longPress(it) }
            )
        }
    }

    @Test
    fun clickActionPressesThenReleases() {
        val log = mutableListOf<String>()
        keypad(log)
        compose.onNode(key('5')).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(listOf("press 5", "release"), log)
    }

    @Test
    fun longClickActionCallsOnLongPress() {
        val log = mutableListOf<String>()
        keypad(log)
        compose.onNode(key('0')).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        assertEquals(listOf("long 0"), log)
    }

    @Test
    fun twoFingersReleaseOnce() {
        val log = mutableListOf<String>()
        keypad(log)
        compose.mainClock.autoAdvance = false
        compose.onNode(key('1')).performTouchInput { down(0, center) }
        compose.onNode(key('3')).performTouchInput { down(1, center) }
        compose.onNode(key('1')).performTouchInput { up(0) }
        assertFalse("one key up of two released the tone: $log", "release" in log)
        compose.onNode(key('3')).performTouchInput { up(1) }
        assertEquals("$log", 1, log.count { it == "release" })
        assertTrue("$log", "press 1" in log && "press 3" in log)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun heldKeyHoldsAPress() {
        var pressed = false
        firstFrame {
            val source = remember { MutableInteractionSource() }
            val isPressed by source.collectIsPressedAsState()
            pressed = isPressed
            GlassKey('5', 72.dp, onPressedListener = null, onLongPress = { false }, voicemail = false, order = 0, interactionSource = source)
        }
        compose.onNode(key('5')).performTouchInput { down(center) }
        compose.waitForIdle()
        assertTrue("the key held holds no press", pressed)
        compose.onNode(key('5')).performTouchInput { up() }
        compose.waitForIdle()
        assertFalse("the key released still holds a press", pressed)
    }
}
