package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performSemanticsAction
import com.yaz.dialer.feature.recents.NumberScreen
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMenuState
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.SearchPill
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 93, 94, 95 and 99, proved on the app's own composables drawn as TabsFirstFrameTest draws a tab (its
 * allowAndSeen and firstFrame's frame), the clock held where the point is about timing (ComposeTestRule.mainClock,
 * autoAdvance off): a menu's row acts in its tap (Menu.kt's DropdownMenuItem onClick), the search pill is one field from
 * end to end (SearchBar.kt's InputField), the tabs' search opens from its magnifier and Back closes it
 * (MainSearchController.onBackPressed), Recents' More pill, the dialpad's three dots and the number page's Call via open the kit's GlassMenu under their anchor (point 168).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * not ported: firstFrame's header and row checks and its pictures (what is asserted here is each point's behaviour),
 * headerBottom, firstRowTop, check (point 94: the search row's own checks below)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class MenusAndSearchTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE
        )
    }

    // firstFrame's frame: the app's theme, look and ground around [body], Left-handed when asked.
    private fun firstFrame(leftHanded: Boolean = false, body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides leftHanded
                    ) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { body() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tabs(tab: TopDestination, leftHanded: Boolean = false) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        firstFrame(leftHanded) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
        }
    }

    // ---- Point 99: the row's action runs in the tap.

    @Test
    fun rowActsInItsTap() {
        var ran = false
        firstFrame {
            val menu = rememberPillMenu()
            Box(Modifier.then(menu.tracker)) {
                Text("Valentina Ivanova")
                PillMenu(menu, listOf(PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE) { ran = true }))
            }
            LaunchedEffect(Unit) { menu.open(haptic = false) }
        }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Call").performClick()
        assertTrue("the row's action did not run in the tap", ran)
        compose.mainClock.autoAdvance = true
    }

    // ---- Point 168: the way back of the long press menu.

    // The menu leaves with its veil: halfway through the exit the blur and dim are still partly there, and at the end the
    // item stands where it stood before the press.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt
    @Test
    fun menuLeavesWithItsVeil() {
        lateinit var menu: PillMenuState
        firstFrame {
            menu = rememberPillMenu()
            Box(Modifier.then(menu.tracker)) {
                Text("Valentina Ivanova")
                PillMenu(menu, listOf(PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE) {}))
            }
            LaunchedEffect(Unit) { menu.open(haptic = false) }
        }
        compose.mainClock.autoAdvance = false
        val before = menu.bounds
        assertTrue("the item has no place", before.width > 0f)
        compose.mainClock.advanceTimeBy(2_000L)
        assertEquals(1f, menu.veil, 0.01f)
        compose.runOnUiThread { menu.close() }
        // The change reaches the composition through the main looper (Compose's global snapshot), then the frames run.
        shadowOf(android.os.Looper.getMainLooper()).idle()
        // Four frames in (64 ms of the exit): still shown, the veil neither whole nor gone.
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("the menu is gone at the first frames", menu.shown)
        assertTrue("the veil is ${menu.veil}, not partly there", menu.veil > 0.05f && menu.veil < 0.95f)
        compose.mainClock.advanceTimeBy(2_000L)
        assertTrue("the menu never left", !menu.shown)
        assertEquals(before, menu.bounds)
        compose.mainClock.autoAdvance = true
    }

    // ---- Point 94: the pill is one field.

    private fun pill() {
        firstFrame {
            var value by remember { mutableStateOf("") }
            SearchPill(value, { value = it }, hint = "", modifier = Modifier.fillMaxWidth().testTag("pill"), floating = true)
        }
    }

    @Test
    fun farEndFocuses() {
        pill()
        compose.onNodeWithTag("pill").performTouchInput { click(Offset(width - 12.dp.toPx(), centerY)) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun glyphFocuses() {
        pill()
        // The glyph: 18 dp from the start, 22 dp wide (SearchPill's END order).
        compose.onNodeWithTag("pill").performTouchInput { click(Offset(29.dp.toPx(), centerY)) }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    // ---- Point 94: the tabs' magnifier.

    private val magnifier = hasContentDescription("Search") and hasClickAction() and SemanticsMatcher("not a field") {
        !it.config.contains(SemanticsProperties.EditableText)
    }

    @Test
    fun noFieldAtStart() {
        tabs(TopDestination.RECENTS)
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onAllNodes(magnifier).assertCountEquals(1)
    }

    @Test
    fun magnifierOpensFocusedField() {
        tabs(TopDestination.RECENTS)
        compose.onNode(magnifier).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onAllNodes(magnifier).assertCountEquals(0)
    }

    // Point 179: the search's opening, frame by frame: the bar never lies over Recents' filters row. The model opens its
    // search as a new list at its top.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    // not ported: onCreateView's own steps (the search fragment's views: in app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#MainTabs)
    private fun barNeverOverTheFilters(scrolledBy: Float) {
        tabs(TopDestination.RECENTS)
        compose.waitForIdle()
        // The list's own node (the one that scrolls vertically), scrolled past its first rows; the root would drag the pager.
        // (the lists of the tabs not shown have no room to scroll: the one with room is Recents')
        val vertical = SemanticsMatcher("a list that scrolls vertically") {
            it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { r -> r.maxValue() > 0f || r.value() > 0f } == true
        } and hasScrollToIndexAction()
        if (scrolledBy > 0f) {
            val lists = compose.onAllNodes(vertical).fetchSemanticsNodes()
            compose.onAllNodes(vertical).onFirst().performScrollToIndex(3)
            compose.waitForIdle()
            val range = compose.onAllNodes(vertical).onFirst().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            assertTrue("the list did not scroll: ${lists.size} lists, value ${range.value()} of ${range.maxValue()}", range.value() > 0f)
        }
        compose.mainClock.autoAdvance = false
        compose.onNode(magnifier).performClick()
        var seen = 0
        val trace = StringBuilder()
        repeat(90) { frame ->
            trace.append("f$frame hdr=${compose.onAllNodes(SemanticsMatcher("heading") { it.config.contains(SemanticsProperties.Heading) }).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.bottom?.toInt()}; ")
            compose.mainClock.advanceTimeByFrame()
            val bar = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            val all = compose.onAllNodesWithText("All").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            if (bar != null && all != null) {
                seen++
                trace.append("f$frame bar=${bar.top.toInt()}-${bar.bottom.toInt()} all=${all.top.toInt()}-${all.bottom.toInt()}; ")
                assertTrue("frame $frame: the bar $bar lies over the All pill $all; $trace", !bar.overlaps(all))
            }
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("the bar and the All pill were never both drawn", seen > 0)
        // The search opens as a new list at its top: the list is back at its start once it is open.
        assertTrue("the list is not back at its start", compose.onAllNodes(vertical).onFirst().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() == 0f)
    }

    @Test
    fun barNeverOverTheFiltersFromRest() = barNeverOverTheFilters(0f)

    @Test
    fun barNeverOverTheFiltersWhenScrolled() = barNeverOverTheFilters(60f)

    @Test
    fun backClosesAndEmpties() {
        tabs(TopDestination.RECENTS)
        compose.onNode(magnifier).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("jo")
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        // A query left would keep the field open (searching || query not empty).
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onAllNodes(magnifier).assertCountEquals(1)
    }

    @Test
    fun leftHandedMagnifierOnTheLeft() {
        tabs(TopDestination.RECENTS, leftHanded = true)
        val width = compose.onRoot().fetchSemanticsNode().size.width
        val node = compose.onNode(magnifier).fetchSemanticsNode()
        assertTrue("the magnifier at ${node.boundsInRoot} is not in the left half of $width", node.boundsInRoot.right <= width / 2f)
    }

    // ---- Point 93: Recents' More pill.

    // The filter pill opened and a type picked as a radio row, as ReviewScreenshotTest's openFilterMenu and pickFilter.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#openFilterMenu
    // not ported: openFilterMenu's collapsed state matcher and frames (the clock runs here), pickFilter (its steps inline below)
    private fun openFilterMenu(label: String) {
        compose.onAllNodes(hasContentDescription(label) and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
    }

    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    // ---- Point 168: a tap opens Material's anchored menu, never the long press menu.

    // Material's own close action on the menu's scrim (GlassMenu's onClickLabel), the menu's Back, acted on without a
    // touch, which the menu laid over the scrim would take.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#aClosedMenuStaysUntilItsTransitionEnds
    // not ported: aClosedMenuStaysUntilItsTransitionEnds (the call's More menu; its frames are the clock's here)
    private val closeAction = SemanticsMatcher("closes the menu") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Close" }

    private fun popups() = compose.onAllNodes(isPopup())

    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    // The pill tapped: it has not moved, the menu is shown under it (its first row's top at or under the pill's bottom),
    // Back closes it; opened again, a row tapped acts and the menu is gone.
    private fun opensUnderItsAnchor(anchor: SemanticsMatcher, firstRow: String, pickedRow: String) {
        val before = compose.onAllNodes(anchor).onFirst().fetchSemanticsNode().boundsInWindow
        compose.onAllNodes(anchor).onFirst().performClick()
        settle()
        popups().assertCountEquals(1)
        val pill = compose.onAllNodes(anchor).onFirst().fetchSemanticsNode().boundsInWindow
        assertEquals("the pill moved", before, pill)
        val row = compose.onAllNodes(hasText(firstRow) and hasAnyAncestor(isPopup())).onFirst().fetchSemanticsNode().boundsInWindow
        assertTrue("the row at $row is not under the pill at $pill", row.top >= pill.bottom)
        compose.onAllNodes(closeAction).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        popups().assertCountEquals(0)
        compose.onAllNodes(anchor).onFirst().performClick()
        settle()
        compose.onAllNodes(hasText(pickedRow) and hasAnyAncestor(isPopup())).onFirst().performClick()
        settle()
        popups().assertCountEquals(0)
    }

    @Test
    fun morePillOpensGlassMenu() {
        tabs(TopDestination.RECENTS)
        opensUnderItsAnchor(hasContentDescription("More") and hasClickAction(), "Outgoing", "Outgoing")
        // The pill now named by its choice opens the menu with that choice selected, as a radio row.
        openFilterMenu("Outgoing")
        compose.onAllNodes(radio and selected and hasText("Outgoing")).assertCountEquals(1)
    }

    // ---- Point 95: the dialpad's three dots.

    private fun twoSims(body: () -> Unit) {
        val telecom = compose.activity.getSystemService(TelecomManager::class.java)
        val handles = listOf("1" to "Orange", "2" to "Free").map { (id, label) ->
            val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
            val builder = PhoneAccount.builder(handle, label)
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
            PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
            telecom.registerPhoneAccount(builder.build())
            handle
        }
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, handles[1])
        try {
            body()
        } finally {
            handles.forEach { telecom.unregisterPhoneAccount(it) }
            shadowOf(telecom).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        }
    }

    @Test
    fun threeDotsOpensGlassMenuUnderTheButton() = twoSims {
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "0612345678", onClose = {}, entries = Calls.people, calls = log) }
        opensUnderItsAnchor(hasContentDescription("More options") and hasClickAction(), "Add 2-sec pause", "Add wait")
    }

    // ---- Point 168: the number page's Call via, under its tiles.

    @Test
    fun callViaOpensGlassMenu() = twoSims {
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = Calls.log(compose.activity.packageName), contacts = Calls.people, canShowKeys = false) }
        compose.onAllNodes(hasText("Call via")).onFirst().performClick()
        settle()
        popups().assertCountEquals(1)
        compose.onAllNodes(radio and selected and hasText("Free")).assertCountEquals(1)
        compose.onAllNodes(closeAction).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
        popups().assertCountEquals(0)
        compose.onAllNodes(hasText("Call via")).onFirst().performClick()
        settle()
        compose.onAllNodes(hasText("Orange") and hasAnyAncestor(isPopup())).onFirst().performClick()
        settle()
        popups().assertCountEquals(0)
    }

    @Test
    fun threeDotsKeepsItsRows() = twoSims {
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "0612345678", onClose = {}, entries = Calls.people, calls = log) }
        compose.onNode(hasContentDescription("More options")).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Add 2-sec pause").assertCountEquals(1)
        compose.onAllNodesWithText("Add wait").assertCountEquals(1)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("Free")).assertCountEquals(1)
    }
}
