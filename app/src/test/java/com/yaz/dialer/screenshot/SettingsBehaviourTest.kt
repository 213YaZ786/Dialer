package com.yaz.dialer.screenshot

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.R
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixAction
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.feature.main.rememberSetupTiles
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.ui.component.SetupTile
import com.yaz.dialer.ui.component.left
import com.yaz.dialer.ui.theme.DialerSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 129 to 132, 135 and 136 (lot 6a), each behaviour proved on the app's own Settings and guide drawn
 * through MainActivity's DialerSurface, as SettingsBothWaysTest draws Settings (settingsAbout) and taps a node found by
 * its text; a dialog with a text field never rests, so its frames are run by hand as ReviewScreenshotTest's
 * openRestless runs them; the activity paused and resumed as PermissionAskTest's showsTheListComingBack does.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsBehaviourTest.kt#ListsBehaviourTest
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBothWaysTest.kt#settingsAbout
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#openRestless
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/ui/component/PermissionAskTest.kt#showsTheListComingBack
 * not ported: firstFrame, tabs, longPressed, clickLabel (ListsBehaviourTest's tabs and menus: Settings is drawn here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SettingsBehaviourTest : ScreenshotBase() {

    // Telecom's quick responses page, so the Calls section shows its tile as on a phone (SettingsScreenshotTest's).
    @Before
    fun telecomQuickResponses() {
        RuntimeEnvironment.setQualifiers(PHONE)
        val telecom = ComponentName("com.android.server.telecom", "com.android.server.telecom.RespondViaSmsSettings")
        val packages = shadowOf(compose.activity.packageManager)
        packages.addActivityIfNotPresent(telecom)
        packages.addIntentFilterForActivity(
            telecom,
            IntentFilter(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        )
        shadowOf(compose.activity.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
    }

    private fun settingsPage() {
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { ReadableScroll { SettingsScreen(onBack = {}) } } }
        }
        compose.waitForIdle()
    }

    // Brought into the page's view first: an open section pushes the rows below it out of the window.
    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    // A dialog with a field: the clock held, frames run one by one, the main looper idled between them so the dialog's
    // window is laid (openRestless and framesUntil).
    private fun frames(count: Int = 30) = repeat(count) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeByFrame()
    }

    private fun openRestless(text: String) {
        compose.mainClock.autoAdvance = false
        compose.onAllNodesWithText(text).onFirst().performClick()
        frames()
    }

    // A node of the dialog, never of the page behind it, as ListsBehaviourTest's pillMenu finds its row.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsBehaviourTest.kt#pillMenu
    private fun inDialog(text: String) = hasText(text) and hasAnyAncestor(isDialog())

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun stated(text: String) = compose.onAllNodes(
        SemanticsMatcher("state $text") { it.config.getOrNull(SemanticsProperties.StateDescription) == text }
    ).fetchSemanticsNodes().size

    private fun prefixes(count: Int) {
        val store: PrefixStore = GlobalContext.get().get()
        store.update { (0 until count).map { BlockedPrefix("+33281${100 + it}", "02 81 ${100 + it}", PrefixAction.BLOCK) } }
    }

    // ---- 129. Long dialogs scroll ----

    // Thirty prefixes: the last one is reached by a scroll inside the dialog, Done still shown.
    @Test
    fun prefixesScrollToTheLast() {
        prefixes(30)
        settingsPage()
        tap("Calls")
        tap("Blocked prefixes")
        compose.onAllNodesWithText("02 81 129").onFirst().performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Done").onFirst().assertIsDisplayed()
    }

    // The prefix entry at the 200 % font on a 360 by 640 dp phone: its last choice is reached, Save is shown.
    @Test
    fun prefixEntryAtTwiceTheFont() {
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setQualifiers("w360dp-h640dp-xhdpi")
            RuntimeEnvironment.setFontScale(2f)
            settingsPage()
            tap("Calls")
            tap("Blocked prefixes")
            openRestless("Add")
            compose.onNode(inDialog("Silence")).performScrollTo().assertIsDisplayed()
            frames()
            compose.onAllNodesWithText("Save").onFirst().assertIsDisplayed()
        } finally {
            RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // ---- 130. The prefix dialog ----

    // The title follows the choice; one line under the field; the sentences about each choice and contacts gone.
    @Test
    fun prefixDialogTitleFollowsTheChoice() {
        // Glass effects off: with the clock held, the glass dialog never reports idle again once a choice changes.
        settings.update { it.copy(glass = false) }
        settingsPage()
        tap("Calls")
        tap("Blocked prefixes")
        openRestless("Add")
        assertEquals(1, count("Block numbers starting with"))
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("0281")
        frames()
        assertEquals(1, compose.onAllNodes(hasText("Covers", substring = true)).fetchSemanticsNodes().size)
        listOf("Rejected before it rings.", "Rings without sound.", "Numbers saved in your contacts always ring.")
            .forEach { assertEquals(it, 0, count(it)) }
        compose.onNode(inDialog("Silence")).performSemanticsAction(SemanticsActions.OnClick)
        frames()
        assertEquals(1, count("Silence numbers starting with"))
        assertEquals(0, count("Block numbers starting with"))
        compose.onNode(inDialog("Silence")).assert(isSelected())
    }


    // ---- 131. Do not disturb during calls after Android's page ----

    private val dndTitle get() = compose.activity.getString(R.string.incall_enable_dnd_title)
    private val notificationManager get() = compose.activity.getSystemService(NotificationManager::class.java)

    private fun comeBack() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    private fun askDnd() {
        settingsPage()
        tap("Calls")
        compose.onAllNodesWithContentDescription(dndTitle).onFirst().performClick()
        compose.waitForIdle()
        assertFalse(settings.current.enableDndInCall)
    }

    // Asked, the access given in Android's page, back: the setting is on.
    @Test
    fun dndOnWhenAccessGiven() {
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)
        askDnd()
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        comeBack()
        assertTrue(settings.current.enableDndInCall)
    }

    // Asked, the access refused, back: still off.
    @Test
    fun dndOffWhenAccessRefused() {
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)
        askDnd()
        comeBack()
        assertFalse(settings.current.enableDndInCall)
    }

    // Back without having asked, the access given meanwhile: unchanged.
    @Test
    fun dndUnchangedWithoutAsking() {
        settings.update { it.copy(enableDndInCall = false) }
        settingsPage()
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        comeBack()
        assertFalse(settings.current.enableDndInCall)
    }

    // ---- 132. The screening role's warning above the sections ----

    private fun screeningRole(held: Boolean) {
        val roles = shadowOf(compose.activity.getSystemService(RoleManager::class.java))
        roles.addAvailableRole(RoleManager.ROLE_CALL_SCREENING)
        if (held) roles.addHeldRole(RoleManager.ROLE_CALL_SCREENING)
    }

    // Role missing, the sections folded on a phone: the warning shown; Calls opened: still once, above it.
    @Test
    fun screeningWarningAboveFoldedSections() {
        screeningRole(held = false)
        settingsPage()
        compose.onAllNodesWithText("Spam calls can ring").onFirst().assertIsDisplayed()
        tap("Calls")
        compose.onAllNodesWithText("Spam calls can ring").assertCountEquals(1)
    }

    // Role missing on a tablet: the warning shown above the list and the page.
    @Test
    fun screeningWarningOnTablet() {
        RuntimeEnvironment.setQualifiers(TABLET)
        screeningRole(held = false)
        settingsPage()
        compose.onAllNodesWithText("Spam calls can ring").onFirst().assertIsDisplayed()
        compose.onAllNodesWithText("Spam calls can ring").assertCountEquals(1)
    }

    // Role held: no warning anywhere, Calls open or not.
    @Test
    fun noScreeningWarningWhenHeld() {
        screeningRole(held = true)
        settingsPage()
        assertEquals(0, count("Spam calls can ring"))
        tap("Calls")
        assertEquals(0, count("Spam calls can ring"))
    }

    // ---- 135. A second line only for a live value ----

    // None of the eight explanations on any section; a tile with a value keeps it (Blocked prefixes, None).
    @Test
    fun noExplainingSecondLines() {
        settingsPage()
        val explanations = listOf(
            "Android's texts", "Android's list", "Android's settings", "Your carrier's", "Which SIM calls",
            "Number, alerts", "Android's sound settings", "Hearing aids, text"
        )
        listOf("Calls", "Network security", "Phone").forEach { section ->
            tap(section)
            explanations.forEach { text ->
                assertEquals("$text in $section", 0, count(text))
                assertEquals("$text as a state in $section", 0, stated(text))
            }
            if (section == "Calls") assertEquals(1, stated("None"))
        }
        // The tiles themselves are still there, named by their title.
        assertTrue(compose.onAllNodesWithContentDescription("Accessibility").fetchSemanticsNodes().isNotEmpty())
    }

    // ---- 136. The guide's Left-handed tile is a preference ----

    // Left-handed off: the tile done, not counted in the steps left, its state Off.
    @Test
    fun leftHandedIsAPreference() {
        settings.update { it.copy(leftHanded = false) }
        var tiles: List<SetupTile> = emptyList()
        compose.activity.setContent {
            val seen = rememberSetupTiles()
            SideEffect { tiles = seen }
        }
        compose.waitForIdle()
        val leftHanded = tiles.first { it.id == "leftHanded" }
        assertTrue(leftHanded.done)
        assertFalse(leftHanded.required)
        assertEquals("Off", leftHanded.state)
        assertEquals(tiles.count { it.id != "leftHanded" && !it.done }, tiles.left())
    }

    private companion object {
        const val PHONE = "w411dp-h914dp-420dpi"
        const val TABLET = "w1280dp-h800dp-320dpi"
    }
}
