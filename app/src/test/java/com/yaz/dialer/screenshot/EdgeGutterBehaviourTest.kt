package com.yaz.dialer.screenshot

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.core.helplines.Item
import com.yaz.dialer.feature.callstats.ALL_TIME
import com.yaz.dialer.feature.callstats.CALL_TYPE_ALL
import com.yaz.dialer.feature.callstats.CallStatsScreen
import com.yaz.dialer.feature.contacts.ContactsScreen
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.helplines.HelplinesScreen
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Point 176: a row's capsule never reaches the window's edge. The model's contact_row.xml keeps its click_target
 * row_end_margin (16 dp) from the end; our PageGutter is that margin. Each screen is drawn at phone width and every
 * node with a click action at least 40 % as wide as the window must keep PageGutter (half a dp of tolerance) from both
 * edges. Bounds are the node's unclipped ones (a capsule cut by the window would read as touching it), as androidx's
 * getUnclippedBoundsInRoot.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/contact_row.xml#click_target
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/BoundsAssertions.kt#getUnclippedBoundsInRoot
 * One exemption: a node whose middle lies outside the window, the tabs' pager page laid out beside the shown one.
 * not ported: assertLeftPositionInRootIsEqualTo and the other assert helpers of BoundsAssertions (this test reads the
 * edges itself), the dialpad's own screens and the screens that need more than their existing setter: the call screen,
 * the number page's menus
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class EdgeGutterBehaviourTest : ScreenshotBase() {

    private fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS
        )
    }

    private var gutterPx = 0f

    private fun firstFrame(leftHanded: Boolean = false, body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    gutterPx = with(LocalDensity.current) { PageGutter.toPx() }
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

    // The unclipped left and right of a node in the root (BoundsAssertions' getUnclippedBoundsInRoot).
    private fun edges(node: SemanticsNode): Pair<Float, Float> {
        val left = node.layoutInfo.coordinates.positionInRoot().x
        return left to left + node.layoutInfo.coordinates.size.width
    }

    private fun assertGutters(state: String) {
        val root = compose.onRoot().fetchSemanticsNode()
        val rootWidth = edges(root).second
        val half = 0.5f * RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val wide = compose.onAllNodes(
            androidx.compose.ui.test.SemanticsMatcher("a wide click") { node ->
                // Exempt: a node whose middle is outside the window (the tabs' pager keeps the next page laid out beside it).
                node.config.getOrNull(SemanticsActions.OnClick) != null && edges(node).let {
                    it.second - it.first >= 0.4f * rootWidth && (it.first + it.second) / 2f in 0f..rootWidth
                }
            }
        ).fetchSemanticsNodes()
        assertTrue("$state: no wide clickable found", wide.isNotEmpty())
        val worst = wide.minOf { node ->
            val (l, r) = edges(node)
            minOf(l, rootWidth - r)
        }
        assertTrue("$state: nearest capsule edge ${worst / (gutterPx / 16f)} dp from the window, gutter 16 dp", worst >= gutterPx - half)
    }

    private fun many(count: Int): List<PhoneEntry> =
        Calls.people + (1..count).map { "+3361000${1000 + it}".let { number ->
            PhoneEntry(contactId = 100L + it, name = "Contact ${it.toString().padStart(3, '0')}", number = number, digits = T9.clean(number), photo = null, starred = false)
        } }

    private fun contacts(entries: List<PhoneEntry>, query: String = "", leftHanded: Boolean = false) {
        allow()
        ContactsStandIn.serve(entries)
        firstFrame(leftHanded) { ContactsScreen(query = query, padding = PaddingValues(), onOpenNumber = {}, entries = entries) }
    }

    @Test
    fun contactsLongListKeepsTheGutter() {
        contacts(many(60))
        assertGutters("contacts, long list, rail at the end")
    }

    @Test
    fun contactsShortListKeepsTheGutter() {
        contacts(Calls.people)
        assertGutters("contacts, short list")
    }

    @Test
    fun contactsLeftHandedLongListKeepsTheGutter() {
        contacts(many(60), leftHanded = true)
        assertGutters("contacts, long list, rail at the start")
    }

    @Test
    fun contactsSearchKeepsTheGutter() {
        contacts(many(60), query = "Contact")
        assertGutters("contacts, search with a query")
    }

    private fun tabs(tab: TopDestination) {
        allow()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        ContactsStandIn.serve(Calls.people)
        val log = Calls.log(compose.activity.packageName)
        firstFrame { MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people) }
    }

    @Test
    fun recentsKeepsTheGutter() {
        tabs(TopDestination.RECENTS)
        assertGutters("recents")
    }

    @Test
    fun favoritesKeepsTheGutter() {
        tabs(TopDestination.FAVORITES)
        assertGutters("favorites")
    }

    @Test
    fun tabsSearchKeepsTheGutter() {
        tabs(TopDestination.CONTACTS)
        compose.onNode(hasContentDescription("Search") and androidx.compose.ui.test.hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("a")
        compose.waitForIdle()
        assertGutters("tabs' search")
    }

    @Test
    fun settingsKeepsTheGutter() {
        allow()
        firstFrame { ReadableScroll { SettingsScreen(onBack = {}) } }
        assertGutters("settings")
    }

    @Test
    fun numberPageKeepsTheGutter() {
        allow()
        val log = Calls.log(compose.activity.packageName)
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = log, contacts = Calls.people, canShowKeys = false) }
        assertGutters("number page")
    }

    // Point 185: the number page keeps no band under the status bar. FloatingFrame lays the status bar's spacer and then
    // an empty top, so the page's top padding is the status bar inset alone, read from the person's header: its row
    // starts 8 dp under the padding, at the higher of the face and the name. The inset is handed to the window's compose
    // view as MainSearchBehaviourTest's listEndsAboveKeyboard hands the keyboard's. A long history (Kenji's hundred
    // calls), scrolled to its end and back.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingFrame
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/EdgeGutterBehaviourTest.kt#EdgeGutterBehaviourTest
    @Test
    fun numberPageHeaderIsTheStatusBarAlone() {
        allow()
        val log = Calls.log(compose.activity.packageName)
        val kenji = Calls.people.first { it.name == "Kenji Watanabe" }
        firstFrame { NumberScreen(number = kenji.number, onBack = {}, onDial = {}, everyCall = log, contacts = Calls.people, canShowKeys = false) }
        val statusBar = 128
        val content = compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val owner = (content.getChildAt(0) as android.view.ViewGroup).getChildAt(0)
        compose.runOnUiThread {
            val insets = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, statusBar, 0, 0))
                .setVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars(), true)
                .build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(owner, insets)
        }
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(androidx.compose.ui.test.hasText("Delete this history"))
        compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.waitForIdle()
        val name = compose.onAllNodes(androidx.compose.ui.test.hasText(kenji.name)).fetchSemanticsNodes()
        val face = compose.onAllNodes(SemanticsMatcher("the face") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open in Contacts" }).fetchSemanticsNodes()
        assertTrue("number page: no person header found", name.isNotEmpty() && face.isNotEmpty())
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val padding = (name + face).minOf { it.layoutInfo.coordinates.positionInRoot().y } - 8f * density
        assertEquals("number page: top padding $padding px, status bar $statusBar px", statusBar.toFloat(), padding, density)
    }

    @Test
    fun helplinesKeepTheGutter() {
        allow()
        val res = compose.activity.resources
        firstFrame { HelplinesScreen(listOf(HelplineItem(res, Item("119", "Child Helpline International", "children"), "")), initiateCall = {}) }
        assertGutters("helplines")
    }

    @Test
    fun callStatisticsKeepTheGutter() {
        allow()
        firstFrame {
            CallStatsScreen(
                calls = emptyMap(), hasReadCallLogPermission = true, callTypeFilter = CALL_TYPE_ALL, accountFilter = null,
                accounts = emptyList(), period = ALL_TIME, filterFrom = -1, filterTo = -1, sortByDuration = true,
                contacts = emptyList(), onFilterChanged = { _, _ -> }, onDateSet = {}, onSortChanged = {}, onAllow = {},
                initiateCall = {}
            )
        }
        assertGutters("call statistics")
    }

    @Test
    fun dialpadMatchesKeepTheGutter() {
        allow()
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "56", onClose = {}, entries = Calls.people, calls = log) }
        assertGutters("dialpad with matches")
    }
}
