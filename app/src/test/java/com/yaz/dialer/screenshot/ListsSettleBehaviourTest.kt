package com.yaz.dialer.screenshot

import android.Manifest
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsProperties
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.yaz.dialer.feature.main.FadeProbe
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.core.helplines.HelplineItem
import com.yaz.dialer.core.helplines.Item
import com.yaz.dialer.feature.helplines.HelplinesScreen
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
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
import kotlin.math.abs

/**
 * Requests.md points 138 to 142 (lot 5b-1), each behaviour proved on the app's own screens drawn as TabsFirstFrameTest
 * draws a tab (its frame around the screen, the qualifiers set first), a row held or swiped as ReviewScreenshotTest finds
 * one by its actions: a swiped history row settles out and Undo brings it back at rest; the letter rail only past a
 * screen, the rows ending where its strip begins, centred without it; the rhythm grown once per page and mirrored right
 * to left; a card's words wrapped whole at 200 %; Helplines' call button the same as Recents'.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#longPressed
 * not ported: headerBottom, firstRowTop and check (TabsFirstFrameTest's own checks), captureMultiDevice (pictures: these
 * tests only assert)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ListsSettleBehaviourTest : ScreenshotBase() {

    private val phone = "w411dp-h914dp-420dpi"
    private var primary = Color.Unspecified
    private var opened: String? = null

    private fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS
        )
    }

    // firstFrame's frame: the app's theme, look and ground around [body], the device, font scale and direction given.
    private fun firstFrame(
        qualifiers: String = phone,
        fontScale: Float = 1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
        body: @Composable () -> Unit
    ) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalLayoutDirection provides direction) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    primary = MaterialTheme.colorScheme.primary
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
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

    private fun tabs(tab: TopDestination, calls: List<CallEntry> = Calls.log(compose.activity.packageName), contacts: List<PhoneEntry> = Calls.people, qualifiers: String = phone, fontScale: Float = 1f) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        if (tab == TopDestination.CONTACTS) ContactsStandIn.serve(contacts)
        firstFrame(qualifiers, fontScale) {
            MainTabs(onOpenSettings = {}, onOpenNumber = { opened = it }, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
    }

    private fun label(action: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.AccessibilityAction<() -> Boolean>>, label: String) =
        SemanticsMatcher("$label action") { it.config.getOrNull(action)?.label == label }

    private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher).fetchSemanticsNodes()

    private fun dp(value: Float) = value * compose.activity.resources.displayMetrics.density

    private fun close(a: Color, b: Color, tolerance: Float = 0.06f) =
        abs(a.red - b.red) < tolerance && abs(a.green - b.green) < tolerance && abs(a.blue - b.blue) < tolerance

    private fun rootPixel(x: Float, y: Float): Color {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        return Color(bitmap.getPixel(x.toInt().coerceIn(0, bitmap.width - 1), y.toInt().coerceIn(0, bitmap.height - 1)))
    }

    private fun base() = Calls.log(compose.activity.packageName).first { it.number == Calls.LONG_NUMBER }

    // ---- 138. A swiped history row stays out ----

    private val historyRow = label(SemanticsActions.OnLongClick, "More")

    private fun fullRows(width: Float) = nodes(historyRow).count { abs(it.boundsInRoot.width - width) < 1f }

    @Test
    fun swipedHistoryRowStaysOut() {
        allow()
        val one = base()
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = listOf(one, one.copy(id = 901, date = one.date - 60_000L)), contacts = Calls.people, canShowKeys = false) }
        val rows = nodes(historyRow)
        assertEquals(2, rows.size)
        val width = rows.first().boundsInRoot.width
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(historyRow).onFirst().performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f, durationMillis = 300) }
        // Until the row has gone: never back whole beside the other one.
        repeat(120) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("the swiped row came back whole", fullRows(width) <= 1)
        }
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun undoBringsSwipedRowBackAtRest() {
        allow()
        val one = base()
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = listOf(one, one.copy(id = 901, date = one.date - 60_000L)), contacts = Calls.people, canShowKeys = false) }
        val width = nodes(historyRow).first().boundsInRoot.width
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(historyRow).onFirst().performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f, durationMillis = 300) }
        compose.mainClock.advanceTimeBy(1_500L)
        assertEquals(1, nodes(historyRow).size)
        compose.onAllNodes(hasText("Undo") and hasClickAction()).onFirst().performClick()
        // The click's state change reaches the composition through the main looper (Compose's global snapshot), then
        // the frames run.
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(1_500L)
        assertEquals(2, fullRows(width))
        compose.mainClock.autoAdvance = true
    }

    // ---- 139. The letter rail ----

    private val strip = hasContentDescription("Jump to a letter")
    private val contactRow = label(SemanticsActions.OnClick, "Open")

    private fun many(): List<PhoneEntry> = (0 until 60).map { i ->
        val number = "+336100${i.toString().padStart(5, '0')}"
        PhoneEntry(contactId = 100L + i, name = "${'A' + i % 26}lex ${'a' + i / 26} Person", number = number, digits = T9.clean(number), photo = null, starred = false)
    }

    @Test
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/contact_row.xml#click_target
    fun fewContactsNoRailRowsKeepTheEndMargin() {
        allow()
        tabs(TopDestination.CONTACTS)
        assertEquals(0, nodes(strip).size)
        val list = nodes(hasScrollToIndexAction()).last().boundsInRoot
        val row = nodes(contactRow and hasText("Joëlle Martin")).single().boundsInRoot
        // The model's row_end_margin on click_target's layout_marginEnd keeps PageGutter at the end; the start stays at the edge:
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/contact_row.xml#click_target
        assertEquals(list.right - dp(16f), row.right, 1f)
        assertEquals(dp(56f), row.left - list.left, 1f)
    }

    @Test
    fun manyContactsRailRowsEndAtStrip() {
        allow()
        tabs(TopDestination.CONTACTS, contacts = many())
        val rail = nodes(strip).single().boundsInRoot
        val rows = nodes(contactRow)
        assertTrue(rows.isNotEmpty())
        rows.forEach { assertTrue("a row reaches under the rail", it.boundsInRoot.right <= rail.left + 0.5f) }
    }

    @Test
    fun manyContactsRowEndOpensNeverScrolls() {
        allow()
        tabs(TopDestination.CONTACTS, contacts = many())
        opened = null
        val first = compose.onAllNodes(contactRow).onFirst()
        val before = first.fetchSemanticsNode().boundsInRoot
        first.performTouchInput { click(Offset(width - 1f, height / 2f)) }
        compose.waitForIdle()
        assertTrue("the row's end did not open it", opened != null)
        assertEquals(before.top, nodes(contactRow).first().boundsInRoot.top, 1f)
    }

    // ---- 140. The rhythm chart ----

    // The chart's place: the labels' row under it spans its width; it ends 6 dp above them, 56 dp tall.
    private fun chart(): Rect {
        val old = nodes(hasText("12 weeks ago")).single().boundsInRoot
        val now = nodes(hasText("This week")).single().boundsInRoot
        val bottom = minOf(old.top, now.top) - dp(6f)
        return Rect(minOf(old.left, now.left), bottom - dp(56f), maxOf(old.right, now.right), bottom)
    }

    // The centre of a week's bar near its top, [index] from the drawing's left.
    private fun barTop(chart: Rect, index: Int): Offset {
        val gap = dp(6f)
        val w = (chart.width - gap * 11) / 12
        return Offset(chart.left + index * (w + gap) + w / 2, chart.top + chart.height * 0.15f)
    }

    @Test
    fun rhythmFullHeightWhenItComesBack() {
        allow()
        val one = base()
        val calls = (0 until 40).map { i -> one.copy(id = 600L + i, date = FIXED_NOW - i * 86_400_000L - 60_000L, duration = 60, kind = CallKind.INCOMING) }
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = calls, contacts = Calls.people, canShowKeys = false) }
        val page = compose.onAllNodes(hasScrollToIndexAction()).onFirst()
        page.performScrollToIndex(30)
        compose.waitForIdle()
        assertEquals(0, nodes(hasText("This week")).size)
        compose.mainClock.autoAdvance = false
        page.performScrollToIndex(0)
        compose.mainClock.advanceTimeByFrame()
        val c = chart()
        assertTrue("the bars grow again", close(rootPixel(barTop(c, 11).x, barTop(c, 11).y), primary))
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun rhythmRightToLeftFirstWeekAtRight() {
        allow()
        val one = base()
        val calls = listOf(
            one.copy(id = 700, date = FIXED_NOW - 11 * 7 * 86_400_000L - 3_600_000L, duration = 60, kind = CallKind.INCOMING),
            one.copy(id = 701, date = FIXED_NOW - 200 * 86_400_000L, duration = 60, kind = CallKind.INCOMING)
        )
        firstFrame(direction = LayoutDirection.Rtl) { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = calls, contacts = Calls.people, canShowKeys = false) }
        val c = chart()
        assertTrue("the first week is not at the right", close(rootPixel(barTop(c, 11).x, barTop(c, 11).y), primary))
        assertFalse(close(rootPixel(barTop(c, 0).x, barTop(c, 0).y), primary))
    }

    // ---- 141. A card's words wrapped whole ----

    @Test
    fun callCardWordsWrapWholeAt200() {
        allow()
        val log = Calls.log(compose.activity.packageName)
        val one = base()
        // Twelve answered calls with one person, the newest: "Incoming ×12, 12 min 34 s" on the first card, three lines
        // at the 200 % font on a 320 dp phone.
        val calls = (0 until 12).map { i -> one.copy(id = 800L + i, date = FIXED_NOW - (i + 1) * 60_000L, duration = 754, kind = CallKind.INCOMING) } +
            log.filter { it.number != Calls.LONG_NUMBER }
        tabs(TopDestination.RECENTS, calls = calls, qualifiers = "w320dp-h640dp-420dpi", fontScale = 2f)
        val words = compose.onAllNodes(hasText("Incoming ×12, 12 min 34 s"), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(words.isNotEmpty())
        words.forEach { node ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            assertFalse("the call's words are cut", layouts.first().hasVisualOverflow)
        }
    }

    // ---- 142. One call button for a card ----

    private val callButton = hasContentDescription("Call") and hasClickAction()

    // The most coloured pixel of a node's picture: the icon's tint over the glass.
    private fun iconTint(): Pair<Rect, Color> {
        val node = compose.onAllNodes(callButton).onFirst()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val bitmap = node.captureToImage().asAndroidBitmap()
        var best = Color.Unspecified
        var chroma = -1f
        for (x in 0 until bitmap.width) for (y in 0 until bitmap.height) {
            val c = Color(bitmap.getPixel(x, y))
            val k = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
            if (k > chroma) {
                chroma = k
                best = c
            }
        }
        return bounds to best
    }

    @Test
    fun helplineCallButtonIsRecents() {
        allow()
        tabs(TopDestination.RECENTS)
        val (recentsBounds, recentsTint) = iconTint()
        val res = compose.activity.resources
        firstFrame { HelplinesScreen(listOf(HelplineItem(res, Item("119", "Child Helpline International", "children"), "")), initiateCall = {}) }
        val (helplineBounds, helplineTint) = iconTint()
        assertEquals(recentsBounds.width, helplineBounds.width, 0.5f)
        assertEquals(recentsBounds.height, helplineBounds.height, 0.5f)
        assertTrue("$recentsTint against $helplineTint", close(recentsTint, helplineTint, 0.03f))
        assertTrue(recentsTint.toArgb() != 0)
    }

    // ---- 182. The top fade, once per page on screen ----

    // Recents scrolled past its first rows, Favorites at rest, the pager held between the two: the fade is drawn from the
    // spans of the pages on screen (PagerLayoutInfo's visiblePagesInfo), Recents' whole, Favorites' none, the two covering
    // the width without a gap or an overlap, on both sides of half way, so nothing flips when currentPage does.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/pager/PagerLayoutInfo.kt#visiblePagesInfo
    // not ported: the other members of PagerLayoutInfo (platform: only the pages' places are read)
    private val roomToScroll = SemanticsMatcher("a list with room to scroll") {
        it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { range -> range.maxValue() > 0f || range.value() > 0f } == true
    } and hasScrollToIndexAction()

    private fun held(fromRecents: Boolean, fraction: Float, picture: String? = null) {
        allow()
        tabs(TopDestination.RECENTS)
        compose.waitForIdle()
        compose.onAllNodes(roomToScroll).onFirst().performScrollToIndex(3)
        compose.waitForIdle()
        // The pager's own scroll action (held between two pages, no snap): ScrollBy moves it by pixels, as RecentsBehaviourTest's
        // own use of SemanticsActions.ScrollBy and PagerLayoutInfo's pageSize (the pages' width).
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/pager/PagerLayoutInfo.kt#visiblePagesInfo
        val frameWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        val pager = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
        val scrollBy = { dx: Float ->
            compose.onAllNodes(pager).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(dx, 0f) }
            compose.waitForIdle()
        }
        if (!fromRecents) scrollBy(-frameWidth)
        scrollBy((if (fromRecents) -fraction else fraction) * frameWidth)
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        // The draw runs when the frame is rendered: a capture renders it.
        compose.onRoot().captureToImage()
        val drawn = FadeProbe.drawn.sortedBy { it.first }
        if (picture != null) compose.onRoot().captureRoboImage(
            "src/test/screenshots/$picture.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
            )
        )
        val lefts = compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().map { it.boundsInRoot.left.toInt() }
        val at = "from ${if (fromRecents) "Recents" else "Favorites"} at $fraction, spans $drawn, lists at $lefts"
        assertEquals("two pages on screen: $at", 2, drawn.size)
        // Favorites is the page on the left, Recents the one on the right.
        assertEquals("Favorites' fade: $at", 0f, drawn[0].third, 0.001f)
        assertEquals("Recents' fade: $at", 1f, drawn[1].third, 0.001f)
        assertEquals("the first span starts the width: $at", 0f, drawn[0].first, 1f)
        assertEquals("no gap nor overlap: $at", drawn[0].second, drawn[1].first, 1f)
        assertEquals("the last span ends the width: $at", frameWidth, drawn[1].second, 1f)
        val edge = if (fromRecents) fraction else 1f - fraction
        assertEquals("the pages' edge follows the finger: $at", edge * frameWidth, drawn[0].second, 0.06f * frameWidth)
    }

    @Test fun fadeApartFromRecentsAt25() = held(true, 0.25f)
    @Test fun fadeApartFromRecentsAt45() = held(true, 0.45f)
    @Test fun fadeApartFromRecentsAt55() = held(true, 0.55f)
    @Test fun fadeApartFromRecentsAt75() = held(true, 0.75f)
    @Test fun fadeApartFromFavoritesAt25() = held(false, 0.25f)
    @Test fun fadeApartFromFavoritesAt45() = held(false, 0.45f)
    @Test fun fadeApartFromFavoritesAt55() = held(false, 0.55f)
    @Test fun fadeApartFromFavoritesAt75() = held(false, 0.75f)

    // The picture of the frame held near 0.3 toward Recents, phone, day (recorded by the session, not here).
    @Test fun swipeRecentsScrolledPicture() = held(false, 0.3f, picture = "tabs_swipe_recents_scrolled_phone_light")
}
