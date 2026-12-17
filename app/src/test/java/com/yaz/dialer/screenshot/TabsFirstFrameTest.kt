package com.yaz.dialer.screenshot

import android.Manifest
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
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
 * Each tab at its FIRST frame, its calls and people already there: the test clock is stopped before the content is set,
 * so no frame of Compose runs after the first layout (a state written by onSizeChanged would wait for one), and the
 * layout is asserted, not only pictured: the topmost row of the list starts at or below the header's bottom (the
 * Settings button and the search field). Then the same once settled. The clock held as Compose's testing guide stops
 * it to look at a frame (ComposeTestRule.mainClock, autoAdvance off,
 * https://developer.android.com/develop/ui/compose/testing/synchronization), the bounds read as Compose's testing
 * guide reads a node's (SemanticsNode.boundsInRoot), the page drawn as Frontr's ScreenshotBase draws one
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#ScreenshotBase
 * not ported: ScreenshotBase's devices, night and plain loops (one phone by day is the case that showed the fault).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class TabsFirstFrameTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    // The tab drawn with the clock stopped: only the first composition and the first layout have run.
    private fun firstFrame(tab: TopDestination) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val log = Calls.log(compose.activity.packageName)
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
                        }
                    }
                }
            }
        }
    }

    // The header's bottom: the lowest of its Settings button and its search field, the field only while it is open
    // (point 94: closed, the tabs show the magnifier beside Settings and no search row).
    private fun headerBottom(): Float =
        listOf(hasContentDescription("Settings"), hasSetTextAction()).maxOf { matcher ->
            compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().maxOfOrNull { it.boundsInRoot.bottom } ?: 0f
        }

    // The top of the highest of the rows named, those of them on screen: the pager keeps the other two tabs composed
    // beside this one, off the window's sides. Read unclipped (positionInRoot), since boundsInRoot clips a node of an
    // off-screen page down to an empty rectangle at the root's corner.
    private fun firstRowTop(rows: List<SemanticsMatcher>): Float {
        val width = compose.onRoot().fetchSemanticsNode().size.width
        return rows.flatMap { compose.onAllNodes(it, useUnmergedTree = true).fetchSemanticsNodes() }
            .filter { it.positionInRoot.x >= 0f && it.positionInRoot.x < width && it.size.height > 0 }
            .minOf { it.positionInRoot.y }
    }

    private fun check(tab: TopDestination, name: String, rows: List<SemanticsMatcher>) {
        firstFrame(tab)
        val header = headerBottom()
        val first = firstRowTop(rows)
        compose.onRoot().captureRoboImage("src/test/screenshots/tabs_${name}_first_frame.png")
        assertTrue("first frame: the first row's top $first is above the header's bottom $header", first >= header)
        compose.mainClock.advanceTimeBy(500L)
        val settledHeader = headerBottom()
        val settledFirst = firstRowTop(rows)
        assertTrue("settled: the first row's top $settledFirst is above the header's bottom $settledHeader", settledFirst >= settledHeader)
        compose.mainClock.autoAdvance = true
    }

    // Favourites' tiles: the three starred people of Calls.
    @Test
    fun favorites() = check(
        TopDestination.FAVORITES, "favorites",
        listOf(hasText("Valentina Ivanova", substring = true), hasText("Marie-Christine", substring = true), hasText("يوسف", substring = true))
    )

    // Recents opens on its All and Missed filters.
    @Test
    fun recents() = check(TopDestination.RECENTS, "recents", listOf(hasText("All"), hasText("Missed")))

    // Contacts opens on "Create new contact", its first row from the first frame (the model's adapter counts it before
    // the loader's cursor is back), then the letter M and Marie-Christine once the rows come.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#getItemCount
    @Test
    fun contacts() = check(
        TopDestination.CONTACTS, "contacts",
        listOf(hasText("Create new contact"), hasText("M"), hasText("Marie-Christine", substring = true))
    )
}
