package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.provider.CallLog
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.MainActivity
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.callstats.CallStatsDetails
import com.yaz.dialer.core.callstats.ContactInfo
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.feature.callstats.ALL_TIME
import com.yaz.dialer.feature.callstats.CALL_TYPE_ALL
import com.yaz.dialer.feature.callstats.CallStatsScreen
import com.yaz.dialer.feature.contacts.ContactsScreen
import com.yaz.dialer.feature.favorites.FavoritesScreen
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * Requests.md points 143 to 146 and point 138's Undo in the fade (lot 5b-2), each behaviour proved on the app's own
 * screens drawn as ListsSettleBehaviourTest draws them: Favorites, Contacts and Call statistics slide a row that stays
 * when the list is filtered; a row brought back by Undo while the list still fades it starts at rest; the number page's
 * Call via lists the accounts and calls with the chosen one; a contact of several numbers shows the calls of each, and
 * Call asks which; the launcher's start pops the inner pages back to the tabs, a plain resume keeps them.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsSettleBehaviourTest.kt#firstFrame
 * not ported: captureMultiDevice (pictures: these tests only assert)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ListsMotionBehaviourTest : ScreenshotBase() {

    private val phone = "w411dp-h914dp-420dpi"

    private fun allow(vararg more: String) {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, *more
        )
    }

    // ListsSettleBehaviourTest's frame: the app's theme, look and ground around [body].
    private fun firstFrame(body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(phone)
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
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

    private fun label(action: androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.semantics.AccessibilityAction<() -> Boolean>>, label: String) =
        SemanticsMatcher("$label action") { it.config.getOrNull(action)?.label == label }

    private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher).fetchSemanticsNodes()

    private fun top(text: String) = nodes(hasText(text)).first().boundsInRoot.top

    // ---- 143. Lists move in place ----

    // The node named [text] slides from where it was to where the change puts it: a few frames after [change], it stands
    // strictly between the two places; once settled, at the new one.
    private fun slides(text: String, change: () -> Unit) {
        compose.waitUntil(5_000L) { nodes(hasText(text)).isNotEmpty() }
        val before = top(text)
        compose.mainClock.autoAdvance = false
        change()
        // The change reaches the composition through the main looper (Compose's global snapshot), then the frames run.
        shadowOf(Looper.getMainLooper()).idle()
        val during = (0 until 30).map {
            compose.mainClock.advanceTimeByFrame()
            top(text)
        }
        compose.mainClock.advanceTimeBy(3_000L)
        val after = top(text)
        compose.mainClock.autoAdvance = true
        assertTrue("the row did not move: $before then $after", abs(before - after) > 20f)
        assertTrue(
            "the row jumped: $before, $during, $after",
            during.any { it > minOf(before, after) + 1f && it < maxOf(before, after) - 1f }
        )
    }

    @Test
    fun favoritesRowSlidesWhenFiltered() {
        allow()
        val query = mutableStateOf("")
        firstFrame {
            FavoritesScreen(query = query.value, padding = PaddingValues(), onOpenNumber = {}, entries = Calls.people, calls = Calls.log(compose.activity.packageName))
        }
        slides("Valentina Ivanova") { query.value = "Valentina" }
    }

    @Test
    fun contactsRowSlidesWhenFiltered() {
        allow()
        ContactsStandIn.serve(Calls.people)
        val query = mutableStateOf("")
        firstFrame { ContactsScreen(query = query.value, padding = PaddingValues(), onOpenNumber = {}, entries = Calls.people) }
        slides("Valentina Ivanova") { query.value = "Valentina" }
    }

    private fun stat(number: String, name: String, incoming: Int = 0, missed: Int = 0): Pair<ContactInfo, CallStatsDetails> {
        val info = ContactInfo(name = name, type = 2, number = number)
        val details = CallStatsDetails(number, CallLog.Calls.PRESENTATION_ALLOWED, null, null, info, "FR", null, 0)
        repeat(incoming) { details.addTimeOrMissed(CallLog.Calls.INCOMING_TYPE, 60) }
        repeat(missed) { details.addTimeOrMissed(CallLog.Calls.MISSED_TYPE, 0) }
        return info to details
    }

    @Test
    fun callStatsCardSlidesWhenFiltered() {
        allow()
        val type = mutableIntStateOf(CALL_TYPE_ALL)
        val calls = mapOf(
            stat("+33612345678", "Marie-Christine Delacroix", incoming = 5),
            stat("+79161234567", "Valentina Ivanova", incoming = 1, missed = 1)
        )
        firstFrame {
            CallStatsScreen(
                calls = calls, hasReadCallLogPermission = true, callTypeFilter = type.intValue, accountFilter = null,
                accounts = emptyList(), period = ALL_TIME, filterFrom = -1, filterTo = -1, sortByDuration = false,
                contacts = emptyList(), onFilterChanged = { _, _ -> }, onDateSet = {}, onSortChanged = {}, onAllow = {},
                initiateCall = {}
            )
        }
        slides("Valentina Ivanova") { type.intValue = CallLog.Calls.MISSED_TYPE }
    }

    // ---- 138. Undo while the row still fades ----

    private val historyRow = label(SemanticsActions.OnLongClick, "More")

    private fun base() = Calls.log(compose.activity.packageName).first { it.number == Calls.LONG_NUMBER }

    @Test
    fun undoInTheFadeBringsRowBackAtRest() {
        allow()
        val one = base()
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = listOf(one, one.copy(id = 901, date = one.date - 60_000L)), contacts = Calls.people, canShowKeys = false) }
        val first = nodes(historyRow).first().boundsInRoot
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(historyRow).onFirst().performTouchInput { swipeLeft(startX = right - 2f, endX = left + 2f, durationMillis = 300) }
        // The frames until the delete: the row leaves the list, the list still fading it.
        var frames = 0
        while (nodes(historyRow).size == 2 && frames < 240) {
            compose.mainClock.advanceTimeByFrame()
            frames++
        }
        assertEquals(1, nodes(historyRow).size)
        // Undo in the next frame.
        compose.onAllNodes(hasText("Undo") and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        shadowOf(Looper.getMainLooper()).idle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        val rows = nodes(historyRow)
        assertEquals(2, rows.size)
        val back = rows.first().boundsInRoot
        assertEquals("the row came back out of place", first.left, back.left, 1f)
        assertEquals("the row came back cut", first.width, back.width, 1f)
        compose.mainClock.autoAdvance = true
        // It takes touches: held, its menu opens.
        compose.onAllNodes(historyRow).onFirst().performTouchInput { longClick() }
        compose.waitForIdle()
        assertTrue(nodes(hasText("Copy number")).isNotEmpty())
    }

    // ---- 144. Call via on the number page ----

    private val telecom: TelecomManager get() = compose.activity.getSystemService(TelecomManager::class.java)

    // A SIM's account as Telecom lists it, as DialpadMenuTest registers one.
    private fun account(id: String, label: String): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
        val builder = PhoneAccount.builder(handle, label)
            .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
        PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
        telecom.registerPhoneAccount(builder.build())
        return handle
    }

    private val callVia = label(SemanticsActions.OnClick, "Call via")

    private fun numberPage(contacts: List<PhoneEntry> = Calls.people, calls: List<com.yaz.dialer.core.calllog.CallEntry> = listOf(base())) =
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = calls, contacts = contacts, canShowKeys = false) }

    @Test
    fun oneAccountNoCallVia() {
        allow(Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE)
        val handle = account("1", "Orange")
        try {
            numberPage()
            assertEquals(0, nodes(callVia).size)
        } finally {
            telecom.unregisterPhoneAccount(handle)
        }
    }

    @Test
    fun twoAccountsCallViaCallsWithTheChosenOne() {
        allow(Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE)
        val handles = listOf(account("1", "Orange"), account("2", "Free"))
        try {
            numberPage()
            compose.onNode(callVia).performClick()
            compose.waitForIdle()
            // Call via's rows are the kit's GlassMenu, a popup (point 168).
            assertEquals(1, nodes(hasText("Orange") and hasAnyAncestor(isPopup())).size)
            assertEquals(1, nodes(hasText("Free") and hasAnyAncestor(isPopup())).size)
            compose.onNode(hasText("Orange") and hasAnyAncestor(isPopup())).performClick()
            compose.waitForIdle()
            val placed = shadowOf(telecom).lastOutgoingCall
            assertNotNull(placed)
            assertEquals(handles[0], placed.phoneAccount)
        } finally {
            handles.forEach { telecom.unregisterPhoneAccount(it) }
        }
    }

    // ---- 145. A contact of several numbers ----

    private val second = "+33698700000"

    private fun twoNumbers(): List<PhoneEntry> = Calls.people + Calls.people.first().copy(number = second, digits = T9.clean(second))

    private fun twoCalls() = listOf(base(), base().copy(id = 902, number = second, date = base().date - 60_000L))

    @Test
    fun severalNumbersEveryCallNamed() {
        allow()
        numberPage(contacts = twoNumbers(), calls = twoCalls())
        assertEquals(2, nodes(historyRow).size)
        // The opened number under the name and on its call; the other number on its call alone.
        val context = compose.activity
        assertEquals(2, nodes(hasText(Numbers.format(context, Calls.LONG_NUMBER))).size)
        assertEquals(1, nodes(hasText(Numbers.format(context, second))).size)
    }

    @Test
    fun severalNumbersCallAsksWhich() {
        allow(Manifest.permission.CALL_PHONE)
        numberPage(contacts = twoNumbers(), calls = twoCalls())
        compose.onNode(label(SemanticsActions.OnClick, "Call")).performClick()
        compose.waitForIdle()
        val context = compose.activity
        assertEquals(1, nodes(hasText(Numbers.format(context, second), substring = true) and hasAnyAncestor(isDialog())).size)
        assertEquals(1, nodes(hasText(Numbers.format(context, Calls.LONG_NUMBER), substring = true) and hasAnyAncestor(isDialog())).size)
    }

    @Test
    fun oneNumberCallsAtOnce() {
        allow(Manifest.permission.CALL_PHONE)
        numberPage()
        compose.onNode(label(SemanticsActions.OnClick, "Call")).performClick()
        compose.waitForIdle()
        assertEquals(0, nodes(isDialog()).size)
        assertEquals(1, nodes(historyRow).size)
    }

    // ---- 146. The launcher's icon shows the tabs ----

    private val settingsButton = hasContentDescription("Settings") and hasClickAction()

    @Test
    fun launcherStartShowsTabsPlainResumeKeepsPage() {
        allow()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true) }
        RuntimeEnvironment.setQualifiers(phone)
        // Robolectric's controller, whose newIntent delivers onNewIntent as Android does to a singleTask activity.
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)).setup()
        try {
            compose.waitForIdle()
            compose.onNode(settingsButton).performClick()
            compose.waitForIdle()
            assertEquals(0, nodes(settingsButton).size)
            // A plain resume keeps the page, and so does an intent that is not the launcher's.
            controller.pause().stop().restart().start().resume()
            controller.newIntent(Intent(Intent.ACTION_MAIN))
            compose.waitForIdle()
            assertEquals(0, nodes(settingsButton).size)
            // The launcher's start: the tabs.
            controller.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            compose.waitForIdle()
            assertEquals(1, nodes(settingsButton).size)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
