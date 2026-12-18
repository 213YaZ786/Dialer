package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.feature.callstats.ALL_TIME
import com.yaz.dialer.feature.callstats.CALL_TYPE_ALL
import com.yaz.dialer.feature.callstats.CallStatsScreen
import com.yaz.dialer.feature.dialpad.allContactsGroupPermissionsUsedInDialer
import com.yaz.dialer.feature.dialpad.getPermissionsCurrentlyDenied
import com.yaz.dialer.feature.favorites.FavoritesScreen
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * Requests.md points 124 to 128 (lot 5a-2), each behaviour proved on the app's own screens drawn as TabsFirstFrameTest
 * draws a tab (its allowAndSeen and firstFrame's frame), a menu held as ReviewScreenshotTest holds one (longPressed,
 * clickLabel, tapText): Call statistics' filters open the kit's PillMenu and act in a row's tap; empty Contacts and
 * Favorites carry the model's action, Favorites with contacts refused asks for them first; the number page's delete
 * dialog says its count in the plural's own form; a menu row whose intent no app answers is not listed and the kit's
 * door says so in a toast (DialerUtils.startActivityWithErrorToast); Clear frequents once, at the frequents' heading.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsFirstFrameTest.kt#firstFrame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#longPressed
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#clickLabel
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#toHistory
 * not ported: headerBottom, firstRowTop and check (TabsFirstFrameTest's own checks), captureMultiDevice (pictures: these
 * tests only assert)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ListsBehaviourTest : ScreenshotBase() {

    private fun allow(contacts: Boolean = true) {
        val granted = mutableListOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)
        if (contacts) granted += listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
        shadowOf(compose.activity.application).grantPermissions(*granted.toTypedArray())
    }

    // firstFrame's frame: the app's theme, look and ground around [body].
    private fun firstFrame(body: @Composable () -> Unit) {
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
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { body() }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tabs(tab: TopDestination, calls: List<CallEntry> = Calls.log(compose.activity.packageName), contacts: List<com.yaz.dialer.core.dial.PhoneEntry> = Calls.people) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        if (tab == TopDestination.CONTACTS) ContactsStandIn.serve(contacts)
        firstFrame {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
    }

    private fun longPressed(label: String, extra: SemanticsMatcher? = null): SemanticsNodeInteraction {
        val held = SemanticsMatcher("long press $label") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label }
        return compose.onAllNodes(if (extra != null) held and extra else held).onFirst()
    }

    private fun clickLabel(label: String) =
        SemanticsMatcher("click $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private val frequent = clickLabel("Call") and SemanticsMatcher("a count of calls") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { Regex("\\d+ calls?").matches(it.text) }
    }

    // ---- 124. Call statistics' filters ----

    private var filtered: Pair<Any?, Int>? = null
    private var sorted: Boolean? = null
    private var dated: Int? = null

    private fun callStats() = firstFrame {
        CallStatsScreen(
            calls = emptyMap(),
            hasReadCallLogPermission = true,
            callTypeFilter = CALL_TYPE_ALL,
            accountFilter = null,
            accounts = emptyList(),
            period = ALL_TIME,
            filterFrom = -1,
            filterTo = -1,
            sortByDuration = true,
            contacts = emptyList(),
            onFilterChanged = { account, type -> filtered = account to type },
            onDateSet = { dated = it },
            onSortChanged = { sorted = it },
            onAllow = {},
            initiateCall = {}
        )
    }

    // The pill opens the kit's GlassMenu under it (a popup, the pill never moving, point 168); Back closes it, a row's
    // tap acts and the menu leaves.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#aClosedMenuStaysUntilItsTransitionEnds
    // not ported: aClosedMenuStaysUntilItsTransitionEnds (the call's More menu; its frames are the clock's here)
    private fun pillMenu(pill: String, row: String) {
        callStats()
        val before = compose.onAllNodes(hasText(pill)).onFirst().fetchSemanticsNode().boundsInWindow
        compose.onAllNodes(hasText(pill)).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodes(isPopup()).assertCountEquals(1)
        val after = compose.onAllNodes(hasText(pill)).onFirst().fetchSemanticsNode().boundsInWindow
        assertEquals("the pill moved", before, after)
        val shown = compose.onAllNodes(hasText(row) and hasAnyAncestor(isPopup())).onFirst().fetchSemanticsNode().boundsInWindow
        assertTrue("the row at $shown is not under the pill at $after", shown.top >= after.bottom)
        val close = SemanticsMatcher("closes the menu") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Close" }
        compose.onAllNodes(close).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(isPopup()).assertCountEquals(0)
        compose.onAllNodes(hasText(pill)).onFirst().performClick()
        compose.waitForIdle()
        compose.onNode(hasText(row) and hasAnyAncestor(isPopup())).performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(isPopup()).assertCountEquals(0)
    }

    @Test
    fun callStatsTypeMenuIsPillMenu() {
        pillMenu("All calls", "Missed")
        assertEquals(null to CallLog.Calls.MISSED_TYPE, filtered)
    }

    @Test
    fun callStatsSortMenuIsPillMenu() {
        pillMenu("By duration", "By count")
        assertEquals(false, sorted)
    }

    @Test
    fun callStatsPeriodMenuIsPillMenu() {
        pillMenu("All time", compose.activity.getString(com.yaz.dialer.core.callstats.DoubleDatePickerDialog.QUICKSELECTION_ENTRIES[0]))
        assertEquals(0, dated)
    }

    // ---- 125. Empty Contacts and Favorites ----

    @Test
    fun contactsEmptyCreatesContact() {
        allow()
        tabs(TopDestination.CONTACTS, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Create new contact")).performClick()
        val started = shadowOf(compose.activity.application).nextStartedActivity
        assertEquals(Intent.ACTION_INSERT, started.action)
        assertEquals(ContactsContract.Contacts.CONTENT_URI, started.data)
    }

    @Test
    fun contactsEmptyToastsWithoutContactsApp() {
        allow()
        shadowOf(compose.activity.application).checkActivities(true)
        tabs(TopDestination.CONTACTS, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Create new contact")).performClick()
        assertEquals("No contacts app available", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun favoritesEmptyPicksFavorite() {
        allow()
        tabs(TopDestination.FAVORITES, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Add favorite")).performClick()
        val started = shadowOf(compose.activity).nextStartedActivityForResult
        assertNotNull("Add favorite starts the pick", started)
        assertEquals(Intent.ACTION_PICK, started.intent.action)
        assertEquals(Phone.CONTENT_URI, started.intent.data)
    }

    @Test
    fun favoritesPickWithoutAppToasts() {
        allow()
        shadowOf(compose.activity.application).checkActivities(true)
        tabs(TopDestination.FAVORITES, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Add favorite")).performClick()
        assertEquals("No app for that on this device", ShadowToast.getTextOfLatestToast())
    }

    // ---- 165. The contacts group asked whole, the write before a favourite's star ----

    // Every activity the screen started for a result, the permission request's included: Robolectric's
    // getPermission_shouldReturnRequestedPermissions reads the request and the intent it starts.
    // https://raw.githubusercontent.com/robolectric/robolectric/master/robolectric/src/test/java/org/robolectric/shadows/ShadowActivityTest.java#getPermission_shouldReturnRequestedPermissions
    private fun startedActions(): List<String?> =
        generateSequence { shadowOf(compose.activity).nextStartedActivityForResult }.map { it.intent.action }.toList()

    // https://raw.githubusercontent.com/robolectric/robolectric/master/robolectric/src/test/java/org/robolectric/shadows/ShadowActivityTest.java#getPermission_shouldReturnRequestedPermissions
    @Test
    fun favoritesWriteDeniedAsksWriteFirst() {
        allow(contacts = false)
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CONTACTS)
        shadowOf(compose.activity.application).denyPermissions(Manifest.permission.WRITE_CONTACTS)
        tabs(TopDestination.FAVORITES, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Add favorite")).performClick()
        compose.waitForIdle()
        val request = shadowOf(compose.activity).lastRequestedPermission
        assertNotNull("Add favorite asks the write", request)
        assertEquals(listOf(Manifest.permission.WRITE_CONTACTS), request.requestedPermissions.toList())
        assertEquals("no pick before the write", false, Intent.ACTION_PICK in startedActions())
    }

    // https://raw.githubusercontent.com/robolectric/robolectric/master/robolectric/src/test/java/org/robolectric/shadows/ShadowActivityTest.java#requestPermissions_granted_doesNotStartRequestIntent
    @Test
    fun favoritesBothHeldPicksAtOnce() {
        allow()
        tabs(TopDestination.FAVORITES, calls = emptyList(), contacts = emptyList())
        compose.onNode(hasText("Add favorite")).performClick()
        assertEquals(null, shadowOf(compose.activity).lastRequestedPermission)
        assertEquals(listOf(Intent.ACTION_PICK), startedActions())
    }

    // The model's getPermissionsCurrentlyDenied on a fresh install, then with the group held.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L223-L242
    @Test
    fun contactsGroupDeniedOnFreshInstall() {
        allow(contacts = false)
        val permissionsCurrentlyDenied = getPermissionsCurrentlyDenied(compose.activity, allContactsGroupPermissionsUsedInDialer)
        assertEquals(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS), permissionsCurrentlyDenied.toList())
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L223-L242
    @Test
    fun contactsGroupDeniedEmptyWhenHeld() {
        allow()
        val permissionsCurrentlyDenied = getPermissionsCurrentlyDenied(compose.activity, allContactsGroupPermissionsUsedInDialer)
        assertEquals(0, permissionsCurrentlyDenied.size)
    }

    // The empty view's Allow asks the group whole, as the model's onEmptyViewActionButtonClicked launches it.
    // https://raw.githubusercontent.com/robolectric/robolectric/master/robolectric/src/test/java/org/robolectric/shadows/ShadowActivityTest.java#getPermission_shouldReturnRequestedPermissions
    @Test
    fun favoritesRefusedAsksTheGroup() {
        allow(contacts = false)
        firstFrame { FavoritesScreen(query = "", padding = PaddingValues(), onOpenNumber = {}, entries = emptyList(), calls = emptyList()) }
        compose.onNode(hasText("Allow")).performClick()
        compose.waitForIdle()
        val request = shadowOf(compose.activity).lastRequestedPermission
        assertNotNull("Allow asks Contacts", request)
        assertEquals(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS), request.requestedPermissions.toList())
    }

    @Test
    fun favoritesRefusedAsks() {
        allow(contacts = false)
        firstFrame { FavoritesScreen(query = "", padding = PaddingValues(), onOpenNumber = {}, entries = emptyList(), calls = emptyList()) }
        assertEquals(1, count("Contacts not allowed"))
        assertEquals(1, count("Allow"))
        assertEquals(0, count("No favorites yet"))
    }

    // ---- 126. The number page's delete dialog ----

    private fun numberDelete(calls: List<CallEntry>) {
        allow()
        firstFrame { NumberScreen(number = Calls.LONG_NUMBER, onBack = {}, onDial = {}, everyCall = calls, contacts = Calls.people, canShowKeys = false) }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Delete this history"))
        compose.waitForIdle()
        compose.onAllNodes(hasText("Delete this history")).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test
    fun numberDeleteOneCall() {
        val one = Calls.log(compose.activity.packageName).first { it.number == Calls.LONG_NUMBER }
        numberDelete(listOf(one))
        assertEquals(1, count("Delete this call?"))
        assertEquals(0, compose.onAllNodes(hasText("leave the call history", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun numberDeleteThreeCalls() {
        val one = Calls.log(compose.activity.packageName).first { it.number == Calls.LONG_NUMBER }
        numberDelete(listOf(one, one.copy(id = 901, date = one.date - 60_000L), one.copy(id = 902, date = one.date - 120_000L)))
        assertEquals(1, count("Delete these 3 calls?"))
    }

    // ---- 127. No dead menu row ----

    @Test
    fun openWithoutAppToasts() {
        shadowOf(compose.activity.application).checkActivities(true)
        NumberActions.message(compose.activity, Calls.LONG_NUMBER)
        assertEquals("No app for that on this device", ShadowToast.getTextOfLatestToast())
    }

    private fun recentsMenu() {
        allow()
        tabs(TopDestination.RECENTS)
        compose.onAllNodes(SemanticsMatcher("a card's long press") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "More"
        } and hasText("Incoming", substring = true))[0].performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
    }

    @Test
    fun recentsMenuHidesRowsWithoutApps() {
        recentsMenu()
        assertEquals(0, count("Send a message"))
        assertEquals(0, count("Open in Contacts") + count("Add to contacts"))
    }

    @Test
    fun recentsMenuShowsRowsWithApps() {
        standInApps(compose.activity)
        recentsMenu()
        assertEquals(1, count("Send a message"))
        assertEquals(1, count("Open in Contacts") + count("Add to contacts"))
    }

    @Test
    fun favoriteMenuHidesRowsWithoutApps() {
        allow()
        tabs(TopDestination.FAVORITES)
        longPressed("More", clickLabel("Call") and hasText("Valentina Ivanova")).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        assertEquals(0, count("Send a message"))
        assertEquals(0, count("Open in Contacts"))
        assertEquals(1, count("Calls"))
    }

    @Test
    fun contactMenuHidesRowsWithoutApps() {
        allow()
        tabs(TopDestination.CONTACTS)
        compose.waitUntil(10_000) { compose.onAllNodes(clickLabel("Open")).fetchSemanticsNodes().isNotEmpty() }
        longPressed("More", clickLabel("Open")).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        assertEquals(0, count("Send a message"))
        assertEquals(0, count("Open in Contacts") + count("Add to contacts"))
    }

    // ---- 128. Clear frequents once, at the heading ----

    @Test
    fun frequentMenuHasNoClear() {
        allow()
        tabs(TopDestination.FAVORITES)
        longPressed("More", frequent).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.waitForIdle()
        assertEquals(0, count("Clear frequents"))
    }

    @Test
    fun frequentsHeadingClearOpensDialog() {
        allow()
        tabs(TopDestination.FAVORITES)
        compose.onNode(hasText("Clear")).performClick()
        compose.waitForIdle()
        assertEquals(1, count("Clear frequently contacted?"))
    }

    @Test
    fun noFrequentsNoHeading() {
        allow()
        tabs(TopDestination.FAVORITES, calls = emptyList())
        assertEquals(0, count("Frequently called"))
        assertEquals(0, count("Clear"))
    }
}

/**
 * Stand-ins for the phone's messaging and contacts apps: an activity of each answering the intents the kit's
 * NumberActions starts (SENDTO smsto, VIEW of a contact, INSERT_OR_EDIT of a contact item), registered in Robolectric's
 * package manager as SettingsScreenshotTest registers Store, so isIntentRegistered finds them.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBothWaysTest.kt#SettingsBothWaysTest
 * not ported: SettingsBothWaysTest's settings and their checks (only the package manager's registration)
 */
fun standInApps(context: Context) {
    val packages = shadowOf(context.packageManager)
    val sms = ComponentName("org.example.sms", "org.example.sms.Compose")
    packages.addActivityIfNotPresent(sms)
    packages.addIntentFilterForActivity(sms, IntentFilter(Intent.ACTION_SENDTO).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataScheme("smsto")
    })
    val contacts = ComponentName("org.example.contacts", "org.example.contacts.Person")
    packages.addActivityIfNotPresent(contacts)
    packages.addIntentFilterForActivity(contacts, IntentFilter(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataScheme("content")
        addDataAuthority(ContactsContract.AUTHORITY, null)
    })
    packages.addIntentFilterForActivity(contacts, IntentFilter(Intent.ACTION_INSERT_OR_EDIT).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addDataType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
    })
}
