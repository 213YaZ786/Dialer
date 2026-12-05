package com.yaz.dialer.screenshot

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.TopDestination
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The main screen's three tabs, Favorites, Recents and Contacts, full and empty, drawn by the app's own MainTabs (the
 * header, the pager, the dock and the dialpad button) over Calls' fixed people and calls, the phone's stores being empty
 * on the JVM. Written as Frontr's SettingsScreenshotTest draws the real screen with Koin started
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * A tab is opened as the app reopens on the tab it was left on (Settings.lastTab), the guide and the dialpad
 * button's show marked as seen, as after a first run. The clock is held: a missed call not seen yet rings for ever.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class TabsScreenshotTest : ScreenshotBase() {

    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    private val log get() = Calls.log(compose.activity.packageName)

    private fun tabs(
        name: String, tab: TopDestination, calls: List<CallEntry>?, contacts: List<PhoneEntry>?, plain: Boolean = false,
        edge: Boolean = false
    ) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
        if (edge) captureEdge(name, held = true, body = body) else capture(name, plain = plain, held = true, body = body)
    }

    @Test
    fun favorites() = tabs("tabs_favorites", TopDestination.FAVORITES, log, Calls.people)

    @Test
    fun favoritesPlain() = tabs("tabs_favorites", TopDestination.FAVORITES, log, Calls.people, plain = true)

    @Test
    fun favoritesEmpty() = tabs("tabs_favorites_empty", TopDestination.FAVORITES, emptyList(), emptyList())

    // Before PhoneBook's first read is back (contacts null): the mark, never "No favorites yet", as LineageOS Dialer's
    // ContactsFragment shows its empty view only in onLoadFinished.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
    @Test
    fun favoritesLoading() = tabs("tabs_favorites_loading", TopDestination.FAVORITES, log, null)

    // The favourites' and the frequently called names whole at 200 % and on a 360 dp phone, by Frontr's captureEdge
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    @Test
    fun favoritesEdge() = tabs("tabs_favorites", TopDestination.FAVORITES, log, Calls.people, edge = true)

    @Test
    fun recents() = tabs("tabs_recents", TopDestination.RECENTS, log, Calls.people)

    @Test
    fun recentsPlain() = tabs("tabs_recents", TopDestination.RECENTS, log, Calls.people, plain = true)

    @Test
    fun recentsEmpty() = tabs("tabs_recents_empty", TopDestination.RECENTS, emptyList(), emptyList())

    @Test
    fun recentsEdge() = tabs("tabs_recents", TopDestination.RECENTS, log, Calls.people, edge = true)

    @Test
    fun contacts() = tabs("tabs_contacts", TopDestination.CONTACTS, log, Calls.people)

    // The Contacts tab with Glass effects off, the dock on Material's floating toolbar, as Frontr's plain pictures.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
    @Test
    fun contactsPlain() = tabs("tabs_contacts", TopDestination.CONTACTS, log, Calls.people, plain = true)

    @Test
    fun contactsEmpty() = tabs("tabs_contacts_empty", TopDestination.CONTACTS, emptyList(), emptyList())

    @Test
    fun contactsEdge() = tabs("tabs_contacts", TopDestination.CONTACTS, log, Calls.people, edge = true)
}
