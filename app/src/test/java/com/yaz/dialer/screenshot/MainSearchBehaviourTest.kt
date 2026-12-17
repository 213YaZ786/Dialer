package com.yaz.dialer.screenshot

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.main.LocalListEnd
import com.yaz.dialer.feature.main.TabFrame
import com.yaz.dialer.feature.main.topFadingEdgeStrength
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 100 and 103 and the kit's PillMenu check, each behaviour proved on the app's own composables drawn
 * as TabsFirstFrameTest draws a tab (its firstFrame's frame): the lists end above the keyboard (imePadding's
 * WindowInsets.ime), a touch on the search's list closes the keyboard or the search (MainSearchController's
 * onSearchListTouch), the dock and the round dialpad button leave while the search is open (hideBottomNav, fab.hide()),
 * the top fade is the current list's own (ScrollView's getTopFadingEdgeStrength), a dock tap buzzes once, the dialpad's
 * search actions stand with contacts refused (NewSearchFragment's onCreateView), a chosen menu row shows the check
 * (DropdownMenuItem's selectedLeadingIcon).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * not ported: firstFrame's clock held (each behaviour here waits for the screen to settle), headerBottom, firstRowTop and
 * their checks (point 100's and 103's own checks below)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class MainSearchBehaviourTest : ScreenshotBase() {

    private fun allow(contacts: Boolean = true) {
        val granted = mutableListOf(
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE
        )
        if (contacts) granted += listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
        shadowOf(compose.activity.application).grantPermissions(*granted.toTypedArray())
    }

    // firstFrame's frame: the app's theme, look and ground around [body]; [view] stands in for the window's view
    // where the haptics are counted.
    private fun firstFrame(view: View? = null, body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides false
                    ) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            if (view != null) CompositionLocalProvider(LocalView provides view) { body() } else body()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tabs(tab: TopDestination = TopDestination.RECENTS, view: View? = null) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        firstFrame(view) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
        }
    }

    private val magnifier = hasContentDescription("Search") and hasClickAction() and SemanticsMatcher("not a field") {
        !it.config.contains(SemanticsProperties.EditableText)
    }
    private val field = hasSetTextAction()
    private val dockTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasContentDescription("Contacts")
    private val roundButton = hasContentDescription("Dialpad")

    private fun openSearch() {
        compose.onNode(magnifier).performClick()
        compose.waitForIdle()
    }

    // A touch down on the middle of the screen, where the current tab's list (or its empty state) lies under the header,
    // and its cancel: the model's onTouch sees the down, no row takes a click.
    private fun touchList() {
        compose.onRoot().performTouchInput {
            down(Offset(centerX, centerY))
            cancel()
        }
        compose.waitForIdle()
    }

    // ---- Point 100, 1: the lists end above the keyboard.

    @Test
    fun listEndsAboveKeyboard() {
        allow()
        var bottom: Dp = (-1).dp
        firstFrame {
            CompositionLocalProvider(LocalListEnd provides 100.dp) {
                TabFrame(title = "Recents", onOpenSettings = {}) { padding ->
                    bottom = padding.calculateBottomPadding()
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        assertEquals(100f, bottom.value, 0.5f)
        // The keyboard's inset handed to the window's compose view, as the platform dispatches it.
        val imeHeight = 900
        val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
        val owner = (content.getChildAt(0) as ViewGroup).getChildAt(0)
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(owner, insets)
        }
        compose.waitForIdle()
        val px = with(compose.density) { bottom.toPx() }
        assertTrue("the list's end, $px px, is under the keyboard's $imeHeight px", px >= imeHeight - 0.5f)
    }

    // ---- Point 100, 2: a touch on the list while the search is open.

    @Test
    fun touchWithQueryClosesKeyboard() {
        allow()
        tabs()
        openSearch()
        compose.onNode(field).performTextInput("o")
        compose.waitForIdle()
        compose.onNode(field).assertIsFocused()
        touchList()
        compose.onNode(field).assertIsNotFocused()
        // The search is still open: the field stays, no magnifier.
        compose.onAllNodes(field).assertCountEquals(1)
        compose.onAllNodes(magnifier).assertCountEquals(0)
    }

    @Test
    fun touchWithoutQueryClosesSearch() {
        allow()
        tabs()
        openSearch()
        compose.onAllNodes(field).assertCountEquals(1)
        touchList()
        compose.onAllNodes(field).assertCountEquals(0)
        compose.onAllNodes(magnifier).assertCountEquals(1)
    }

    // ---- Point 100, 3: the dock and the round button leave while the search is open.

    @Test
    fun dockAndButtonHiddenWhileSearching() {
        allow()
        tabs()
        compose.onAllNodes(dockTab).assertCountEquals(1)
        compose.onAllNodes(roundButton).assertCountEquals(1)
        openSearch()
        compose.onAllNodes(dockTab).assertCountEquals(0)
        compose.onAllNodes(roundButton).assertCountEquals(0)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onAllNodes(dockTab).assertCountEquals(1)
        compose.onAllNodes(roundButton).assertCountEquals(1)
    }

    // ---- Point 103, 4: the fade is the current list's own.

    @Test
    fun restingTabHasNoFade() {
        allow()
        lateinit var scrolled: LazyListState
        lateinit var resting: LazyListState
        firstFrame {
            scrolled = rememberLazyListState()
            resting = rememberLazyListState()
            Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("scrolled"), state = scrolled) {
                    items(60) { Text("Row $it") }
                }
                LazyColumn(Modifier.fillMaxSize().testTag("resting"), state = resting) {
                    items(60) { Text("Row $it") }
                }
            }
        }
        compose.onNodeWithTag("scrolled").performScrollToIndex(20)
        compose.waitForIdle()
        val length = 200f
        assertEquals(1f, topFadingEdgeStrength(scrolled, length), 0f)
        assertEquals(0f, topFadingEdgeStrength(resting, length), 0f)
        assertEquals(0f, topFadingEdgeStrength(null, length), 0f)
    }

    // ---- Point 103, 5: one haptic per dock tap.

    // The window's view as the haptics see it, counting each performHapticFeedback; a view group, as the ripple looks
    // for the nearest one to hold its drawing.
    private class CountingView(context: Context) : FrameLayout(context) {
        var count = 0
        override fun performHapticFeedback(feedbackConstant: Int): Boolean {
            count++
            return true
        }
    }

    @Test
    fun dockTapBuzzesOnce() {
        allow()
        val view = CountingView(compose.activity)
        tabs(TopDestination.RECENTS, view)
        view.count = 0
        compose.onNode(dockTab).performClick()
        compose.waitForIdle()
        assertEquals("haptics played by one dock tap", 1, view.count)
    }

    // ---- Point 103, 6: contacts refused, the search actions with the ask above them.

    @Test
    fun actionsListedWithContactsRefused() {
        allow(contacts = false)
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "0612345678", onClose = {}, entries = emptyList(), calls = log) }
        val ask = compose.onNode(hasText("Allow contacts"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        listOf("Create new contact", "Add to a contact", "Send SMS").forEach { label ->
            val row = compose.onAllNodes(hasText(label), useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
            assertTrue("$label at $row is not under the ask at $ask", row.top >= ask.bottom)
        }
    }

    @Test
    fun askAloneWithNoDigits() {
        allow(contacts = false)
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "", onClose = {}, entries = emptyList(), calls = log) }
        compose.onAllNodes(hasText("Allow contacts"), useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodes(hasText("Send SMS"), useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Kit: a chosen PillMenu row shows the check in place of its own icon.

    // The row named "Outgoing" drawn as a picture, its icon [icon], chosen or not.
    private fun row(icon: ImageVector, selected: Boolean): Bitmap {
        firstFrame {
            val menu = rememberPillMenu()
            Box(Modifier.then(menu.tracker)) {
                Text("Recents")
                PillMenu(menu, listOf(PillItem(icon, "Outgoing", PillMotion.BOUNCE, selected = selected) {}))
            }
            LaunchedEffect(Unit) { menu.open(haptic = false) }
        }
        compose.waitForIdle()
        return compose.onNode(hasText("Outgoing") and hasClickAction()).captureToImage().asAndroidBitmap()
    }

    @Test
    fun chosenRowShowsCheck() {
        allow()
        // Not chosen, each row its own icon: two icons, two pictures.
        assertFalse("two icons drew the same row", row(AppIcons.Call, false).sameAs(row(AppIcons.Message, false)))
        // Chosen, whatever its icon the row shows the check: one picture.
        assertTrue("a chosen row drew its own icon", row(AppIcons.Call, true).sameAs(row(AppIcons.Message, true)))
    }
}
