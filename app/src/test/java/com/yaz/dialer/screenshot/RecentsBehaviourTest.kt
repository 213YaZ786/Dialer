package com.yaz.dialer.screenshot

import android.Manifest
import android.app.KeyguardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.yaz.dialer.feature.call.islandSmall
import com.yaz.dialer.feature.call.tabsIslandRoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.feature.call.WavesTag
import com.yaz.dialer.feature.main.TabFrame
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalFrameScroll
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.LocalGlassBackdrop
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 121, 122, 123 and 164, each behaviour proved on the app's own MainTabs drawn as TabsFirstFrameTest
 * draws a tab (its allowAndSeen and firstFrame's frame): the action mode's bar pinned in the tabs' controls row, its
 * count never "0 selected" while it leaves, the filters back once it is gone, Back closing it (CallLogAdapter's
 * actionModeCallback and updateActionBar); the Undo bar riding TabFrame's overlay with the recorded backdrop
 * (FloatingFrame's overlay); the missed calls read when the call log tab is left or the screen stops from it, never on
 * a timer nor under the keyguard (OldMainActivityPeer's setCurrentTab and onActivityStop, CallLogFragment's
 * markMissedCallsAsReadAndRemoveNotifications); the island in the top row laid as Material's centred bar lays its title
 * (TopAppBarLayout), its name and clock whole. A call going on is laid in CallStore's state as TabsScreenshotTest's
 * callGoingOn lays it, its frames run one by one as its frames().
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsScreenshotTest.kt#callGoingOn
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsScreenshotTest.kt#frames
 * not ported: headerBottom, firstRowTop and check (TabsFirstFrameTest's own checks), tabs, listed, openIsland
 * (TabsScreenshotTest's pictures)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class RecentsBehaviourTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    // firstFrame's frame: the app's theme, look and ground around [body], at [qualifiers].
    // [direction] right to left as CallNetworkLineTest's firstFrame provides it.
    private fun firstFrame(qualifiers: String = PHONE, leftHanded: Boolean = false, direction: LayoutDirection = LayoutDirection.Ltr, body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalLayoutDirection provides direction) {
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
    }

    private fun tabs(tab: TopDestination = TopDestination.RECENTS, qualifiers: String = PHONE, held: Boolean = false) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        if (held) compose.mainClock.autoAdvance = false
        firstFrame(qualifiers) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
        }
        if (held) frames() else compose.waitForIdle()
    }

    // TabsScreenshotTest's frames: with the clock held, frames laid out one by one.
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // A card taken by a tap on its face (point 92), as RecentsFaceSelectTest's onAvatarClick.
    private fun selectOne() {
        compose.onAllNodes(hasContentDescription("Select ", substring = true)).onFirst().performClick()
        compose.waitForIdle()
    }

    private val leave = hasContentDescription("Leave the selection") and hasClickAction()
    private val allFilter = hasText("All") and hasClickAction()

    // Whether a node is placed on the window: an unplaced one (the filters under the action mode) has no bounds.
    private fun shown(matcher: SemanticsMatcher): Boolean =
        compose.onAllNodes(matcher).fetchSemanticsNodes().any { it.layoutInfo.isPlaced && it.boundsInRoot.width > 0f }

    // ---- Points 189, 191 and 192.

    private val dialpadButton = hasContentDescription("Dialpad") and hasClickAction()

    // Point 189: the round button opens the dialpad by its semantics action, as TalkBack's double tap presses it.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#applySemantics
    // not ported: applySemantics (the button's own, in navigation/DialerApp.kt: read here by its action)
    @Test
    fun dialpadButtonPressedBySemantics() {
        tabs()
        val five = hasContentDescription("5") and hasClickAction()
        compose.onAllNodes(five).assertCountEquals(0)
        compose.onNode(dialpadButton).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.onAllNodes(five).assertCountEquals(1)
    }

    // Point 191: the long named card on the tablet keeps its call line whole, one line of bodyMedium's 14 sp or more
    // (drawn without its line height).
    @Test
    fun longNamedCardKeepsItsCallLineOnTablet() {
        tabs(qualifiers = TABLET)
        val line = compose.onAllNodes(hasText("1 h 02 min", substring = true), useUnmergedTree = true).fetchSemanticsNodes().single()
        val least = with(line.layoutInfo.density) { 14.sp.toPx() }
        assertTrue("the call line is ${line.boundsInRoot.height} px tall", line.boundsInRoot.height >= least)
    }

    // Point 192: scrolled to its end during a selection, the last card stands above the dialpad button.
    @Test
    fun selectionListEndsAboveDialpadButton() {
        tabs()
        selectOne()
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Today"))).performScrollToKey("call/14")
        compose.waitForIdle()
        val cards = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
            .filter { it.layoutInfo.isPlaced && it.boundsInRoot.width > 0f }
        val last = cards.maxOf { it.boundsInRoot.bottom }
        val button = compose.onNode(dialpadButton).fetchSemanticsNode().boundsInRoot.top
        assertTrue("the last card ends at $last, the button starts at $button", last <= button)
    }

    // ---- Point 121: the action mode's bar.

    @Test
    fun actionModeBarPinnedWhenScrolled() {
        tabs()
        selectOne()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        // The list scrolled to its last card: the head of the list (its first day, Today) is gone.
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Today"))).performScrollToKey("call/14")
        compose.waitForIdle()
        compose.onAllNodesWithText("Today").assertCountEquals(0)
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNode(leave).assertIsDisplayed()
    }

    @Test
    fun noZeroSelectedWhileLeaving() {
        tabs()
        selectOne()
        compose.mainClock.autoAdvance = false
        compose.onNode(leave).performClick()
        repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText("0 selected").assertCountEquals(0)
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
    }

    @Test
    fun filtersBackOnceBarGone() {
        tabs()
        selectOne()
        assertFalse("the filters are hidden while the action mode lives", shown(allFilter))
        compose.mainClock.autoAdvance = false
        compose.onNode(leave).performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertTrue("the bar is still leaving", compose.onAllNodesWithText("1 selected").fetchSemanticsNodes().isNotEmpty())
        assertFalse("the filters wait for the bar to be gone", shown(allFilter))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
        assertTrue("the filters are back", shown(allFilter))
    }

    @Test
    fun backClosesActionMode() {
        tabs()
        selectOne()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
        compose.onAllNodes(leave).assertCountEquals(0)
    }

    // ---- Point 187: the action mode's bar lies over the filters' room, the list does not move.

    // Frame by frame, the clock held as noZeroSelectedWhileLeaving, so the bar's fade and size are seen whole.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/RecentsBehaviourTest.kt#RecentsBehaviourTest
    @Test
    fun listStaysStillThroughSelection() {
        tabs()
        val heading = compose.onNodeWithText("Today")
        fun top() = heading.fetchSemanticsNode().boundsInRoot.top
        val before = top()
        fun stillFor(what: String) = repeat(60) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals("Today's top $what, frame $it", before, top(), 0.5f)
        }
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasContentDescription("Select ", substring = true)).onFirst().performClick()
        stillFor("while the bar comes in")
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNode(leave).performClick()
        stillFor("while the bar leaves")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodesWithText("1 selected").assertCountEquals(0)
        assertEquals("Today's top once the selection has ended", before, top(), 0.5f)
    }

    @Test
    fun barLiesOverFiltersRoomAndCoversNoRow() {
        tabs()
        val filter = compose.onNode(allFilter).fetchSemanticsNode().boundsInRoot
        selectOne()
        val bar = compose.onNode(leave).fetchSemanticsNode().boundsInRoot
        assertTrue("the bar $bar lies over the filters' room $filter", bar.top < filter.bottom && bar.bottom > filter.top)
        val rows = (compose.onAllNodesWithText("Today").fetchSemanticsNodes() +
            // The cards' faces, not the bar's own Select all.
            compose.onAllNodes(hasContentDescription("Select ", substring = true) and !hasContentDescription("Select all")).fetchSemanticsNodes())
            .filter { it.layoutInfo.isPlaced }
        assertTrue("rows on screen", rows.size > 1)
        rows.forEach { assertTrue("a row at ${it.boundsInRoot} starts above the bar's bottom ${bar.bottom}", it.boundsInRoot.top >= bar.bottom - 0.5f) }
    }

    // ---- Point 122: the Undo bar on TabFrame's overlay.

    @Test
    fun overlayHasBackdrop() {
        var backdrop: Any? = null
        var frameScroll: Modifier? = null
        firstFrame {
            TabFrame(title = "Recents", onOpenSettings = {}, overlay = {
                backdrop = LocalGlassBackdrop.current
                frameScroll = LocalFrameScroll.current
            }) { Box(Modifier.fillMaxSize()) }
        }
        compose.waitForIdle()
        assertNotNull("the overlay has the recorded backdrop, so its panes are glass", backdrop)
        assertNotNull(frameScroll)
    }

    @Test
    fun undoBarRidesTheFrame() {
        tabs()
        selectOne()
        compose.onNode(hasContentDescription("Delete") and hasClickAction()).performClick()
        compose.waitForIdle()
        val undo = hasText("Undo") and hasClickAction()
        compose.onNode(undo).assertIsDisplayed()
        // Not drawn inside the pager's page (which scrolls sideways) but over the frame.
        val inPager = SemanticsMatcher("inside a scrolling page") { node ->
            var parent = node.parent
            var inside = false
            while (parent != null) {
                if (parent.config.getOrNull(SemanticsActions.ScrollBy) != null &&
                    parent.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
                ) inside = true
                parent = parent.parent
            }
            inside
        }
        compose.onAllNodes(undo and inPager).assertCountEquals(0)
    }

    // ---- Point 123: missed calls read when the tab is left.

    // The call log's provider, counting the updates that mark calls read (CallHistory's markMissedSeen writes NEW = 0).
    class CountingCallLog : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
            if (values?.containsKey(CallLog.Calls.NEW) == true) marked++
            return 0
        }

        companion object {
            @Volatile
            var marked = 0
        }
    }

    // Recents in front with missed calls not seen in CallHistory's own entries (set as its load sets them, by
    // reflection: the JVM has no call log).
    private fun recentsWithMissed() {
        CountingCallLog.marked = 0
        Robolectric.buildContentProvider(CountingCallLog::class.java).create(CallLog.AUTHORITY)
        tabs()
        offMainDone("The call log's first read")
        compose.waitForIdle()
        val history: CallHistory = GlobalContext.get().get()
        @Suppress("UNCHECKED_CAST")
        val entries = CallHistory::class.java.getDeclaredField("_entries").apply { isAccessible = true }.get(history) as MutableStateFlow<List<CallEntry>>
        entries.value = Calls.log(compose.activity.packageName)
        compose.waitForIdle()
    }

    private fun marked(): Int {
        offMainDone("The missed calls' update")
        compose.waitForIdle()
        return CountingCallLog.marked
    }

    private fun toFavorites() {
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab) and hasContentDescription("Favorites")).performClick()
        compose.waitForIdle()
    }

    @Test
    fun missedStayUnseenWhileShown() {
        recentsWithMissed()
        compose.mainClock.advanceTimeBy(5_000)
        compose.waitForIdle()
        assertEquals("shown 5 s, the missed calls stay unseen", 0, marked())
    }

    @Test
    fun missedReadWhenTabLeft() {
        recentsWithMissed()
        toFavorites()
        assertEquals("another tab chosen, the missed calls are read", 1, marked())
    }

    @Test
    fun missedNotReadWhenLocked() {
        recentsWithMissed()
        shadowOf(compose.activity.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        toFavorites()
        assertEquals("under the keyguard, nothing is read", 0, marked())
    }

    @Test
    fun missedReadWhenStoppedFromTab() {
        recentsWithMissed()
        // Past the model's 3 s on the tab (its timeSelected read from the system clock).
        android.os.SystemClock.setCurrentTimeMillis(FIXED_NOW + 4_000)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals("the screen stopped from the tab, the missed calls are read", 1, marked())
    }

    // ---- Point 164: the island in the top row.

    private fun callGoingOn(name: String) {
        val store: CallStore = GlobalContext.get().get()
        @Suppress("UNCHECKED_CAST")
        val state = CallStore::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(store) as MutableStateFlow<CallsState>
        state.value = CallsState(
            calls = listOf(
                CallInfo(
                    id = 1, phase = CallPhase.ACTIVE, name = name, number = "+33698765432",
                    connectedAt = FIXED_NOW - 247_000L, isConference = false, canHold = true, canMute = true,
                    canMerge = false, canSwap = false, endedReason = null, sims = emptyList()
                )
            )
        )
    }

    private val island = SemanticsMatcher("the island") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Back to the call" }

    // Each text of the island laid out whole: no line cut by an ellipsis, nothing past its bounds.
    private fun islandTextsWhole(name: String) {
        val texts = compose.onAllNodes(hasAnyAncestor(island) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        val shown = texts.map { it.config[SemanticsProperties.Text].joinToString("") }
        assertTrue("the name in $shown", name in shown)
        assertTrue("the clock in $shown", "04:07" in shown)
        // The face's letter is the avatar's own drawing, not a text of the island's row.
        texts.filter { it.config[SemanticsProperties.Text].joinToString("") in listOf(name, "04:07") }.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
            val result = results.single()
            val text = result.layoutInput.text.text
            // Its lines end inside its laid out width, none past its height.
            val right = (0 until result.lineCount).maxOf { result.getLineRight(it) }
            assertTrue("$text runs past its width: $right in ${result.size}", right <= result.size.width + 0.5f)
            assertFalse("$text runs past its height", result.didOverflowHeight)
            assertTrue("$text is cut", (0 until result.lineCount).none { result.isLineEllipsized(it) })
        }
    }

    @Test
    fun islandWholeOnPhone() {
        callGoingOn("Joëlle Martin")
        tabs(held = true)
        islandTextsWhole("Joëlle Martin")
        compose.onAllNodesWithTag(WavesTag, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun islandWholeOnNarrowPhone() {
        callGoingOn("Joëlle")
        tabs(qualifiers = NARROW, held = true)
        islandTextsWhole("Joëlle")
        compose.onAllNodesWithTag(WavesTag, useUnmergedTree = true).assertCountEquals(0)
    }

    // The call screen's fold target (CallActivity's tabsIslandRoom and islandSmall, in the same window) beside the island
    // as MainTabs' TabFrame lays it, within a pixel: its middle and its width. A node's place read as TabsFirstFrameTest's
    // headerBottom reads one (boundsInRoot), the tabs drawn as its firstFrame, the clock held as TabsScreenshotTest's frames.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#headerBottom
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
    // not ported: firstRowTop, check (TabsFirstFrameTest's own checks)
    private fun foldEndsOnIsland(qualifiers: String, leftHanded: Boolean, direction: LayoutDirection = LayoutDirection.Ltr) {
        callGoingOn("Joëlle Martin")
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        var foldWidth = 0f
        var foldMiddle = 0f
        compose.mainClock.autoAdvance = false
        firstFrame(qualifiers, leftHanded, direction) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val (room, middleX) = tabsIslandRoom(maxWidth, LocalLeftHanded.current)
                val density = LocalDensity.current
                foldWidth = with(density) { islandSmall(room).width.toPx() }
                foldMiddle = with(density) { middleX.toPx() }
                MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
            }
        }
        frames(120)
        val bounds = compose.onAllNodes(island).fetchSemanticsNodes().single().boundsInRoot
        assertEquals("the island's width", bounds.width, foldWidth, 1f)
        assertEquals("the island's middle", bounds.center.x, foldMiddle, 1f)
    }

    // Each a window of its own, as TabsFirstFrameTest's tests each check one tab.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#recents
    @Test
    fun foldEndsOnIslandPhone() = foldEndsOnIsland(PHONE, leftHanded = false)

    @Test
    fun foldEndsOnIslandPhoneLeftHanded() = foldEndsOnIsland(PHONE, leftHanded = true)

    @Test
    fun foldEndsOnIslandTablet() = foldEndsOnIsland(TABLET, leftHanded = false)

    // Right to left (point 164's leftover): TabFrame mirrors the row, the fold's middle with it. Each a window of its
    // own, as TabsFirstFrameTest's tests each check one tab.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#recents
    // not ported: check (in app/src/test/java/com/yaz/dialer/screenshot/RecentsBehaviourTest.kt#foldEndsOnIsland)
    @Test
    fun foldEndsOnIslandPhoneRtl() = foldEndsOnIsland(PHONE, leftHanded = false, LayoutDirection.Rtl)

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#recents
    @Test
    fun foldEndsOnIslandPhoneLeftHandedRtl() = foldEndsOnIsland(PHONE, leftHanded = true, LayoutDirection.Rtl)

    @Test
    fun foldEndsOnIslandTabletRtl() = foldEndsOnIsland(TABLET, leftHanded = false, LayoutDirection.Rtl)

    @Test
    fun titleCentredWithoutCall() {
        tabs()
        val title = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and hasText("Recents"), useUnmergedTree = true)
            .fetchSemanticsNodes().single()
        val width = compose.onRoot().fetchSemanticsNode().size.width
        assertEquals(width / 2f, title.boundsInRoot.center.x, 1f)
    }

    private companion object {
        const val PHONE = "w411dp-h914dp-420dpi"
        const val NARROW = "w320dp-h720dp-320dpi"
        const val TABLET = "w1280dp-h800dp-320dpi"
    }
}
