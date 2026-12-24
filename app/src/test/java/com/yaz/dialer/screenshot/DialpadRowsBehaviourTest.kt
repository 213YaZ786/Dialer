package com.yaz.dialer.screenshot

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.longClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.dialpad.SpeedDialDialog
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.DockItem
import com.yaz.dialer.ui.component.FloatingDock
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 116, 117, 119 and the correction to 114, each behaviour proved on its attribute, drawn on the
 * app's own composables in DialpadLayoutBehaviourTest's frame (firstFrame: the app's theme, look and ground, the
 * window's size set first): Speed dial asks which number of a person who has several, each with its type, and stores
 * the one tapped (DisambigDialog's insertOptions), one number taken at once; a search action's icon bare, no container
 * of its own (search_action_layout.xml's search_action_image), the match rows centred in their column on a wide window;
 * a tap on the dock's ring selecting the tab under it (NavigationBarItem's item reaching the bar's edge); the tabs'
 * title drawn as FloatingTop's (bold, the accent); SOS's word in the error role at rest; point 163, the dock's new dot
 * at its icon's top end in both directions of text.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadLayoutBehaviourTest.kt
 * not ported: DialpadLayoutBehaviourTest's point 113, 114, 115 and 118 tests (in app/src/test/java/com/yaz/dialer/screenshot/DialpadLayoutBehaviourTest.kt#DialpadLayoutBehaviourTest)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadRowsBehaviourTest : ScreenshotBase() {

    private fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE
        )
    }

    private val savedFontScale = RuntimeEnvironment.getFontScale()

    @After
    fun fontBack() {
        if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
    }

    // The theme's colours, read in the frame.
    private var primary = Color.Unspecified
    private var error = Color.Unspecified
    // The ink of a heading on the ground (the look's headingTint).
    private var heading: Color? = null

    // firstFrame's frame, the window's [qualifiers] and [glass] set first.
    private fun firstFrame(
        qualifiers: String = "w411dp-h914dp-420dpi",
        glass: Boolean = true,
        body: @Composable () -> Unit
    ) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    primary = MaterialTheme.colorScheme.primary
                    error = MaterialTheme.colorScheme.error
                    val look = rememberGlassLook(MaterialTheme.colorScheme, glass, quiet = true, liquidZones = true)
                    heading = look?.headingTint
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

    private fun pad(typed: String, qualifiers: String = "w411dp-h914dp-420dpi", glass: Boolean = true) {
        val log = Calls.log(compose.activity.packageName)
        firstFrame(qualifiers, glass) { DialpadScreen(initial = typed, onClose = {}, entries = Calls.people, calls = log) }
    }

    private fun px(dp: Dp): Float = dp.value * compose.activity.resources.displayMetrics.density

    // Unclipped: a node laid past the window keeps its whole size.
    private fun bounds(node: SemanticsNode): Rect = Rect(node.positionInRoot, node.size.toSize())

    private fun textStyleOf(node: SemanticsNode): androidx.compose.ui.text.TextStyle {
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style
    }

    // ---- Point 116.

    private fun entry(id: Long, name: String, number: String) =
        PhoneEntry(contactId = id, name = name, number = number, digits = T9.clean(number), photo = null, starred = false)

    private val two = listOf(entry(20, "Nadia Amrani", "+33612340001"), entry(20, "Nadia Amrani", "+33612340002"))
    private val one = listOf(entry(21, "Paul Girard", "+33612340003"))

    // Ahead of the pictures' people, so both show in the dialog's list without a scroll. With these two alone the
    // dialog's window ends its opening with a layout still asked of its compose root, which Robolectric never runs
    // while the clock waits (no draw pass on the JVM): waitForIdle times out. With the clock moved frame by frame, as
    // a phone's Choreographer moves it, the same dialog settles in 12 frames (no recomposition, no frame awaited, no
    // layout left), and one measureAndLayout clears the asked layout for good: an artefact of the JVM, not a loop.
    private val people = two + one + Calls.people

    // 2 held on an empty dialpad, no one given it yet: the speed dial's choice, as ReviewScreenshotTest's dialpadSpeedDial
    // opens it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#dialpadSpeedDial
    private fun speedDial() {
        allow()
        val log = Calls.log(compose.activity.packageName)
        firstFrame { DialpadScreen(initial = "", onClose = {}, entries = people, calls = log) }
        compose.onNode(hasContentDescription("2") and hasClickAction()).performTouchInput { longClick() }
        compose.waitForIdle()
    }

    // DisambigDialog's onVoiceOptionClicked: the tapped channel's number is the one kept.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#onVoiceOptionClicked
    @Test
    fun speedDialStoresTheSecondNumber() {
        speedDial()
        compose.onNode(hasText("Nadia Amrani") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertNull("a person with two numbers was taken at once", settings.current.speedDial[2])
        compose.onNode(hasText(Numbers.format(compose.activity, "+33612340002")) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("+33612340002", settings.current.speedDial[2])
    }

    // DisambigDialog is shown only for a contact without one avenue: one number is taken at once.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#show
    @Test
    fun speedDialTakesASingleNumberAtOnce() {
        speedDial()
        compose.onNode(hasText("Paul Girard") and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("+33612340003", settings.current.speedDial[2])
        compose.onAllNodesWithText(Numbers.format(compose.activity, "+33612340003")).assertCountEquals(0)
    }

    // DisambigDialog's insertOption: each channel's label (speed_dial_label) beside its number (speed_dial_number). The
    // dialog drawn on its own once the first frame is laid, as a tap opens its window.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#insertOption
    @Test
    fun speedDialNamesEachNumbersType() {
        var picked: String? = null
        firstFrame {
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            if (shown) SpeedDialDialog(
                digit = 2,
                people = People.of(people).sortedByDescending { it.starred },
                onPick = { picked = it },
                onDismiss = {},
                label = { if (it.number.endsWith("2")) "Work" else "Mobile" }
            )
        }
        compose.onNode(hasText("Nadia Amrani") and hasClickAction()).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Mobile, " + Numbers.format(compose.activity, "+33612340001")).assertCountEquals(1)
        compose.onNode(hasText("Work, " + Numbers.format(compose.activity, "+33612340002")) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals("+33612340002", picked)
    }

    // ---- Point 117.

    // A zone is a Material Surface, which marks itself a container (Surface.kt's semantics, isContainer, the
    // traversal group to come): inside the action's row none may stand, the icon bare as search_action_image. Digits
    // no one has, so the actions alone fill the list.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt#Surface
    @Test
    fun searchActionIconHasNoContainer() {
        allow()
        pad("99999")
        val row = hasClickAction() and hasAnyDescendant(hasText("Create new contact"))
        compose.onAllNodes(row, useUnmergedTree = true).assertCountEquals(1)
        val container = SemanticsMatcher("a container") { node ->
            node.config.any { (key, _) -> key.name == "IsContainer" || key.name == "IsTraversalGroup" }
        }
        val zones = compose.onAllNodes(hasAnyAncestor(row) and container, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("zones inside the action's row: ${zones.map { it.size }}", 0, zones.size)
    }

    @Test
    fun matchRowsCentredOnAWideWindow() {
        allow()
        pad("56", qualifiers = "w1600dp-h900dp-xhdpi")
        val list = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        val listAt = bounds(list)
        val rows = compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasScrollToIndexAction())).fetchSemanticsNodes()
        assertTrue("no row", rows.isNotEmpty())
        rows.forEach { node ->
            val at = bounds(node)
            assertTrue("the list $listAt is not wider than a row $at", listAt.width > at.width + 1f)
            assertEquals("a row at $at is not centred in the list $listAt", listAt.center.x, at.center.x, 1f)
        }
    }

    // ---- Point 119.

    private val tabs = listOf(DockItem(AppIcons.Star, "Favorites"), DockItem(AppIcons.Recents, "Recents"), DockItem(AppIcons.Person, "Contacts"))

    private fun dock(onSelect: (Int) -> Unit) {
        firstFrame(glass = false) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                FloatingDock(tabs, position = 0f, onSelect = onSelect)
            }
        }
    }

    // The icon of a tab: its centre is the drawn pill's (64 by 48 dp, inside 8 dp of ring).
    private fun iconCentre(label: String): Offset =
        bounds(compose.onNode(hasContentDescription(label) and SemanticsMatcher("an icon") {
            it.config.getOrNull(SemanticsProperties.ContentDescription) != null && it.config.getOrNull(SemanticsActions.OnClick) == null
        }, useUnmergedTree = true).fetchSemanticsNode()).center

    @Test
    fun dockRingAboveATabSelectsIt() {
        var selected: Int? = null
        dock { selected = it }
        val icon = iconCentre("Contacts")
        // 4 dp into the ring above the pill.
        compose.onRoot().performTouchInput { click(Offset(icon.x, icon.y - px(24.dp) - px(4.dp))) }
        compose.waitForIdle()
        assertEquals(2, selected)
        selected = null
        // 4 dp into the ring under it.
        compose.onRoot().performTouchInput { click(Offset(icon.x, icon.y + px(24.dp) + px(4.dp))) }
        compose.waitForIdle()
        assertEquals(2, selected)
    }

    @Test
    fun dockRingBeforeTheFirstTabSelectsIt() {
        var selected: Int? = null
        dock { selected = it }
        val icon = iconCentre("Favorites")
        compose.onRoot().performTouchInput { click(Offset(icon.x - px(32.dp) - px(4.dp), icon.y)) }
        compose.waitForIdle()
        assertEquals(0, selected)
        selected = null
        val last = iconCentre("Contacts")
        compose.onRoot().performTouchInput { click(Offset(last.x + px(32.dp) + px(4.dp), last.y)) }
        compose.waitForIdle()
        assertEquals(2, selected)
    }

    // ---- Point 163: the dock's new dot at its icon's top end, as BadgedBox places a badge.

    // The centre of the accent's pixels around the Recents tab (the dot, the one thing in the accent there with glass
    // off) and the centre of its icon, Recents marked new, in [direction]; dockRingAboveATabSelectsIt's dock and icon.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadRowsBehaviourTest.kt#dockRingAboveATabSelectsIt
    private fun dotAndIcon(direction: LayoutDirection): Pair<Offset, Offset> {
        val marked = tabs.mapIndexed { index, item -> if (index == 1) item.copy(dot = true) else item }
        firstFrame(glass = false) {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FloatingDock(marked, position = 0f, onSelect = {})
                }
            }
        }
        val icon = iconCentre("Recents")
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val accent = primary.toArgb()
        val reach = px(40.dp).toInt()
        var sumX = 0f
        var sumY = 0f
        var count = 0
        for (y in (icon.y.toInt() - reach).coerceAtLeast(0) until (icon.y.toInt() + reach).coerceAtMost(image.height)) {
            for (x in (icon.x.toInt() - reach).coerceAtLeast(0) until (icon.x.toInt() + reach).coerceAtMost(image.width)) {
                val pixel = image.getPixel(x, y)
                val distance = abs(android.graphics.Color.red(pixel) - android.graphics.Color.red(accent)) +
                    abs(android.graphics.Color.green(pixel) - android.graphics.Color.green(accent)) +
                    abs(android.graphics.Color.blue(pixel) - android.graphics.Color.blue(accent))
                if (distance < 24) {
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }
        assertTrue("no dot drawn", count > 0)
        return Offset(sumX / count, sumY / count) to icon
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadRowsBehaviourTest.kt#dockRingAboveATabSelectsIt
    @Test
    fun dockDotAtTheIconsTopEnd() {
        val (dot, icon) = dotAndIcon(LayoutDirection.Ltr)
        assertTrue("the dot at $dot is not above the icon at $icon", dot.y < icon.y)
        assertTrue("the dot at $dot is not after the icon at $icon", dot.x > icon.x)
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadRowsBehaviourTest.kt#dockRingAboveATabSelectsIt
    @Test
    fun dockDotAtTheIconsTopEndRightToLeft() {
        val (dot, icon) = dotAndIcon(LayoutDirection.Rtl)
        assertTrue("the dot at $dot is not above the icon at $icon", dot.y < icon.y)
        assertTrue("the dot at $dot is not after the icon at $icon", dot.x < icon.x)
    }

    @Test
    fun tabsTitleAsFloatingTop() {
        allow()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        firstFrame { MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people) }
        compose.mainClock.advanceTimeBy(1500L)
        val title = compose.onAllNodes(hasText("Recents"), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
            .minBy { it.boundsInRoot.top }
        val style = textStyleOf(title)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(heading, style.color)
    }

    // ---- The correction to point 114.

    @Test
    fun sosWordInTheErrorRole() {
        allow()
        pad("")
        val word = compose.onAllNodes(hasText("SOS"), useUnmergedTree = true).fetchSemanticsNodes()
            .single { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
        assertEquals(error, textStyleOf(word).color)
    }
}
