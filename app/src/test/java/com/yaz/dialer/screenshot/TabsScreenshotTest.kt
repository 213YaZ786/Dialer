package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.graphics.Color
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.contacts.ContactDisplayPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.core.context.GlobalContext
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
        edge: Boolean = false, window: Boolean = false, interact: () -> Unit = {}
    ) {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = tab.ordinal) }
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
        // The contacts tab names, sorts and files its people by Android's contacts provider (ContactsCursorLoader): the
        // stand-in answers for these people, and each picture waits for its rows.
        val people = contacts.orEmpty()
        // The rows come once the loader is back, as the model's fragment fills its list in onLoadFinished.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
        val shown: () -> Unit = if (tab == TopDestination.CONTACTS && people.isNotEmpty()) {
            ContactsStandIn.serve(people)
            val rows = 1 + people.distinctBy { it.contactId }.size
            fun() {
                listed(rows)
                interact()
            }
        } else interact
        if (edge) captureEdge(name, interact = shown, window = window, held = true, body = body)
        else capture(name, interact = shown, window = window, plain = plain, held = true, body = body)
    }

    // The loader runs off the main thread (ContactsScreen's produceState on Dispatchers.IO). With the clock held, the
    // content set for a picture after another on the same activity is composed only at the next frame: until then the
    // semantics are the previous picture's, its list already counted. So one frame, the loader's work waited for, then
    // frames laid out one by one (framesUntil, as swapMidpoint) until the contacts list (the vertical list holding
    // "Create new contact"), not the previous picture's, counts the add row and every person, its CollectionInfo, as
    // Compose's lazy lists tell their count to accessibility services, and shows a person, Bob.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyList.kt
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint
    private fun listed(rows: Int) {
        val list = hasScrollToIndexAction() and hasAnyDescendant(hasText("Create new contact")) and hasAnyDescendant(hasText("Bob"))
        frames(1)
        offMainDone("The contacts tab's loader")
        framesUntil("The contacts list with its $rows rows and Bob") {
            val counted = compose.onAllNodes(list).fetchSemanticsNodes().firstOrNull {
                it.id != shownList &&
                    it.config.getOrNull(SemanticsProperties.CollectionInfo)?.let { info -> info.rowCount == rows && info.columnCount == 1 } == true
            }
            counted?.let { shownList = it.id } != null
        }
        frames(5)
    }

    // The contacts list the last picture showed, by its semantics id.
    private var shownList: Int? = null

    // A call going on, laid in CallStore's state as its publish() lays Telecom's calls (the private _state set by
    // reflection: the JVM has no Telecom), so the header shows the island where the tab's name goes.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#publish
    private fun callGoingOn(name: String = "Joëlle Martin", number: String = "+33698765432") {
        val store: CallStore = GlobalContext.get().get()
        @Suppress("UNCHECKED_CAST")
        val state = CallStore::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(store) as MutableStateFlow<CallsState>
        state.value = CallsState(
            calls = listOf(
                CallInfo(
                    id = 1, phase = CallPhase.ACTIVE, name = name, number = number,
                    connectedAt = FIXED_NOW - 247_000L, isConference = false, canHold = true, canMute = true,
                    canMerge = false, canSwap = false, endedReason = null, sims = emptyList()
                )
            )
        )
    }

    // The island held open (requests.md point 9): its controls drawn below the header over the search and the list, the
    // header's row and the cards where they are with the island folded. Held through its long press action
    // ("The call's controls"), as Compose's performSemanticsAction runs a node's action; the clock is stopped before
    // its 4.5 s fold back.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Actions.kt#performSemanticsAction
    private fun openIsland() {
        compose.onNode(SemanticsMatcher("the island's long press") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "The call's controls"
        }).performSemanticsAction(SemanticsActions.OnLongClick)
    }

    // The island lays out in a subcomposition of the header: with the clock held, frames are laid out one by one so its
    // entrance runs before the picture, as CallScreenshotTest's frames() and Frontr's FoldersScreenshotTest#menuTravel.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#menuTravel
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // The island folded in the header, then held open: the same row height, the same cards.
    @Test
    fun recentsIsland() {
        callGoingOn()
        tabs("tabs_recents_island", TopDestination.RECENTS, log, Calls.people, interact = { frames() })
    }

    @Test
    fun recentsIslandOpen() {
        callGoingOn()
        tabs("tabs_recents_island_open", TopDestination.RECENTS, log, Calls.people, interact = {
            frames()
            openIsland()
            frames()
        })
    }

    // The island's fixed shape with the tablet's longest name (requests.md point 12), folded and held open, at 200 %
    // and on a 360 dp phone: the name shrinks to 14 sp before its end is cut (Frontr's captureEdge).
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    @Test
    fun recentsIslandLongName() {
        callGoingOn("Marie-Christine Delacroix-Beaumont", Calls.LONG_NUMBER)
        tabs("tabs_recents_island_long", TopDestination.RECENTS, log, Calls.people, edge = true, interact = { frames() })
    }

    @Test
    fun recentsIslandOpenLongName() {
        callGoingOn("Marie-Christine Delacroix-Beaumont", Calls.LONG_NUMBER)
        tabs("tabs_recents_island_open_long", TopDestination.RECENTS, log, Calls.people, edge = true, interact = {
            frames()
            openIsland()
            frames()
        })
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

    // Requests.md point 30: two SIMs, each its own colour (Robolectric's ShadowTelecomManager, each enabled as the
    // hidden PhoneAccount.Builder.setIsEnabled marks a SIM's account, READ_PHONE_STATE granted), as DialpadScreenshotTest's
    // twoSims; let go after. The calls over them (Calls.simLog): the marks after the kind's glyph (HD, Wi-Fi, video,
    // RTT, assisted dialing), the SIM's label in its colour under the line, "Free via ..." for the call through another
    // number, the days under Today, Yesterday and Older.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/PhoneCallDetailsHelper.java#setPhoneCallDetails
    private fun twoSims(draw: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val telecom = compose.activity.getSystemService(TelecomManager::class.java)
        val handles = listOf(
            Triple("1", "Orange", Color.rgb(255, 121, 0)),
            Triple("2", "Free", Color.rgb(205, 30, 37))
        ).map { (id, label, color) ->
            val handle = PhoneAccountHandle(ComponentName.unflattenFromString(Calls.SIM_SERVICE)!!, id)
            val builder = PhoneAccount.builder(handle, label)
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
                .setHighlightColor(color)
            PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
            telecom.registerPhoneAccount(builder.build())
            handle
        }
        try {
            draw()
        } finally {
            handles.forEach { telecom.unregisterPhoneAccount(it) }
        }
    }

    @Test
    fun recentsSims() = twoSims { tabs("tabs_recents_sims", TopDestination.RECENTS, Calls.simLog(), Calls.people) }

    @Test
    fun recentsSimsEdge() = twoSims { tabs("tabs_recents_sims", TopDestination.RECENTS, Calls.simLog(), Calls.people, edge = true) }

    // The list's end (requests.md point 20): "Clear call history" under the last card, as the number page ends with
    // "Delete this history". Every missed call seen, so nothing rings and the clock may run while the list scrolls:
    // Compose's performScrollToKey scrolls Recents' list (its IndexForKey and ScrollToIndex actions) to the button's item,
    // "clear", the last: the list rests at its end. The list is the vertical one holding the All and Missed filters (the
    // pager composes every tab and scrolls too, sideways), found once before it scrolls the filters away.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Actions.kt#performScrollToKey
    private val seen get() = log.map { it.copy(isNew = false) }

    private fun toListEnd() {
        compose.mainClock.autoAdvance = true
        compose.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                hasAnyDescendant(hasText("All")) and hasAnyDescendant(hasText("Missed"))
        ).performScrollToKey("clear")
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun recentsEnd() = tabs("tabs_recents_end", TopDestination.RECENTS, seen, Calls.people, interact = ::toListEnd)

    @Test
    fun recentsEndEdge() = tabs("tabs_recents_end", TopDestination.RECENTS, seen, Calls.people, edge = true, interact = ::toListEnd)

    // Under the Missed filter the list ends without "Clear call history" (it would read as clearing only the missed
    // calls): the filter touched, the short list whole on the screen, the button absent, asserted with Compose's
    // assertCountEquals on the nodes holding its text.
    // https://github.com/androidx/androidx/blob/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Assertions.kt#assertCountEquals
    @Test
    fun recentsMissed() = tabs("tabs_recents_missed", TopDestination.RECENTS, log, Calls.people, interact = {
        compose.onNode(SemanticsMatcher("the Missed filter") {
            it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text } == listOf("Missed") &&
                it.config.getOrNull(SemanticsActions.OnClick) != null
        }).performClick()
        compose.mainClock.advanceTimeBy(500L)
        compose.onAllNodes(hasText("Clear call history")).assertCountEquals(0)
    })

    // The button touched: "Clear call history?" in a window of its own (ZoneAlertDialog), so the whole screen is taken,
    // as CallScreenshotTest's postDialWait; the window laid out between frames, as its frames() gives a menu's window.
    @Test
    fun recentsClear() = tabs("tabs_recents_clear", TopDestination.RECENTS, seen, Calls.people, window = true, interact = {
        toListEnd()
        compose.onNodeWithText("Clear call history").performClick()
        frames()
    })

    // The first card held (requests.md point 19): the kit's long press menu in a window of its own, with "Edit before
    // call" after "Copy number". Held through the card's long press action ("More"), as openIsland holds the island;
    // the pager composes every tab, so the card is Recents' first incoming call (Favorites' tiles say no kind).
    @Test
    fun recentsMenu() = tabs("tabs_recents_menu", TopDestination.RECENTS, log, Calls.people, window = true, interact = {
        // A phone's messaging and contacts apps, so the menu lists the rows they answer (point 127).
        standInApps(compose.activity)
        compose.onAllNodes(SemanticsMatcher("a card's long press") {
            it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "More"
        } and hasText("Incoming", substring = true))[0].performSemanticsAction(SemanticsActions.OnLongClick)
        frames()
    })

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

    // Fourteen people, past RAIL_FROM, so the letter rail stands at the list's end beside the cards, its touch laid over
    // their end padding as LineageOS's FastScroller over its RecyclerView: Calls' people (the longest name, the Arabic
    // one) and six more of other countries, phone and tablet by day and night, then at 200 % and on a 360 dp phone.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/fragment_contacts.xml#fast_scroller
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    private val many = Calls.people + listOf(
        "Hans Müller" to "+4915112345678", "Lucía Fernández" to "+34612345678", "Priya Sharma" to "+919812345678",
        "João Silva" to "+5511912345678", "Chen Wei" to "+8613812345678", "Emma de Vries" to "+31612345678"
    ).mapIndexed { i, (name, number) ->
        PhoneEntry(contactId = 21L + i, name = name, number = number, digits = T9.clean(number), photo = null, starred = false)
    }

    @Test
    fun contactsRail() = tabs("tabs_contacts_rail", TopDestination.CONTACTS, log, many)

    @Test
    fun contactsRailEdge() = tabs("tabs_contacts_rail", TopDestination.CONTACTS, log, many, edge = true)

    // Settings' Sort by and Name format both on the last name, as the model's display options set them
    // (ContactDisplayPreferences): the names family name first, filed under its letter.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/xml/display_options_settings.xml
    @Test
    fun contactsLastName() {
        settings.update {
            it.copy(sortOrder = ContactDisplayPreferences.SortOrder.BY_ALTERNATIVE, displayOrder = ContactDisplayPreferences.DisplayOrder.ALTERNATIVE)
        }
        tabs("tabs_contacts_lastname", TopDestination.CONTACTS, log, many)
    }
}
