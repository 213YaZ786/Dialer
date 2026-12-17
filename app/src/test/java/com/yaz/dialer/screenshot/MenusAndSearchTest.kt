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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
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
 * (MainSearchController.onBackPressed), Recents' More pill and the dialpad's three dots open the kit's PillMenu.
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

    @Test
    fun morePillOpensPillMenu() {
        tabs(TopDestination.RECENTS)
        openFilterMenu("More")
        // The types of call as choices; none chosen yet (All is the first pill).
        compose.onAllNodes(radio and hasText("Outgoing")).assertCountEquals(1)
        compose.onAllNodes(radio and hasText("Outgoing")).onFirst().performClick()
        compose.waitForIdle()
        // The pill now named by its choice opens the menu with that choice selected.
        openFilterMenu("Outgoing")
        compose.onAllNodes(radio and selected and hasText("Outgoing")).assertCountEquals(1)
    }

    // ---- Point 95: the dialpad's three dots.

    @Test
    fun threeDotsOpensPillMenu() {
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
            val log = Calls.log(compose.activity.packageName)
            firstFrame { DialpadScreen(initial = "0612345678", onClose = {}, entries = Calls.people, calls = log) }
            compose.onNode(hasContentDescription("More options")).performClick()
            compose.waitForIdle()
            compose.onAllNodesWithText("Add 2-sec pause").assertCountEquals(1)
            compose.onAllNodesWithText("Add wait").assertCountEquals(1)
            compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("Free")).assertCountEquals(1)
        } finally {
            handles.forEach { telecom.unregisterPhoneAccount(it) }
            shadowOf(telecom).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        }
    }
}
