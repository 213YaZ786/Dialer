package com.yaz.dialer.feature.contacts

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.isVideoCallButtonVisible
import com.yaz.dialer.core.call.placeVideoCall
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.ui.component.ChoiceDialog
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.Person
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.data.contacts.ContactDisplayPreferencesImpl
import com.yaz.dialer.data.contacts.ContactRow
import com.yaz.dialer.data.contacts.ContactsCursor
import com.yaz.dialer.data.contacts.ContactsCursorLoader
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.feature.main.LocalTabScroll
import com.yaz.dialer.feature.dialpad.allContactsGroupPermissionsUsedInDialer
import com.yaz.dialer.feature.dialpad.getPermissionsCurrentlyDenied
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.SegmentedGap
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.component.segmentedShape
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.customColors
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/**
 * Everyone in the phone's contacts who has a number, as LineageOS Dialer's
 * contacts tab lists them: "Create new contact" first, then each person
 * under the letter of the address book index, named and sorted as
 * Settings' Name format and Sort by choose, with a search on top. A tap
 * opens the calls with them, a long press offers the rest, Call first;
 * making or changing a contact opens the Contacts app.
 * The header and the search belong to MainTabs (one for the three tabs, as Fossify Phone's
 * https://github.com/FossifyOrg/Phone activity_main.xml main_menu): this tab filters with its [query] and
 * draws under the header by [padding], as our Contacts' Page(...).
 */
@Composable
fun ContactsScreen(
    query: String, padding: PaddingValues, onOpenNumber: (String) -> Unit,
    // The phone's contacts as the store reads them, null until its first read is back; a screenshot test gives fixed
    // ones here, the phone's store being empty on the JVM, as Contacts' ListScreen takes `all`.
    entries: List<com.yaz.dialer.core.dial.PhoneEntry>? = koinInject<PhoneBook>().let { b ->
        b.entries.collectAsState().value.takeIf { b.loaded.collectAsState().value }
    },
    // The tabs' search is open: the list shows at its start, as the model opens its search as a new list at its top.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    searchOpen: Boolean = false
) {
    val book: PhoneBook = koinInject()
    val haptics = rememberHaptics()
    var allowed by remember { mutableStateOf(book.canRead()) }
    // Read again on each return, as SMS's conversations read the role again: the contacts allowed in Android's page
    // for the app show at once.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
    LifecycleResumeEffect(Unit) {
        allowed = book.canRead()
        onPauseOrDispose { }
    }
    // Asked while Android still asks; refused for good, the dialog says so and opens Android's page for the app, as
    // SMS's place and microphone (ui/component/PermissionHelp.kt).
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
    // The contacts group asked whole, its denied ones only (the write too, for a favourite's star), as the model's
    // SpeedDialFragment asks them; the read alone decides the list.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onEmptyViewActionButtonClicked
    // not ported: Assert.checkArgument (platform: the ask shows only while the read is denied), LogUtil.i (platform: no personal data in logs)
    val ask = rememberPermissionAsk(
        getPermissionsCurrentlyDenied(LocalContext.current, allContactsGroupPermissionsUsedInDialer),
        title = "Contacts are off",
        message = "Allow Contacts for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { allowed = book.canRead() }
    LaunchedEffect(allowed) { if (allowed) book.refresh() }
    val people = remember(entries) { People.of(entries.orEmpty()) }
    val context = LocalContext.current
    // The model's loader, made as ContactsFragment's onCreateLoader makes it, run off the main thread again each time
    // the phone book or a choice of Name format and Sort by changes; its cursor held only while the tab is drawn.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#L223-L225
    val settingsStore: SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    val cursor by produceState<ContactsCursor?>(null, allowed, entries, settings.displayOrder, settings.sortOrder) {
        if (allowed && entries != null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    ContactsCursorLoader(context, ContactDisplayPreferencesImpl(settingsStore), hasPhoneNumbers = true).loadInBackground()
                }.getOrNull()
            }
        }
    }
    // The rows the tab shows (each with its person from the phone book, only those a typed search finds), and the
    // model's adapter over them, "Create new contact" its first row.
    val shown = remember(cursor, people, query) { cursor?.let { shownCursor(it, people, query) } }
    val adapter = remember(shown) { ContactsAdapter(shown?.cursor, Header.ADD_CONTACT) }
    val list = rememberLazyListState()
    // The scroll state goes up to MainTabs: the header's drag and the dock's drag scroll this list.
    val handUp = LocalTabScroll.current
    LaunchedEffect(list) { handUp?.invoke(list) }
    // NewSearchFragment's onCreateView: the search list starts at its top, at its opening and at each query.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    LaunchedEffect(searchOpen, query) { if (searchOpen) list.scrollToItem(0) }

      // The frame gives the whole width (as SMS's); the list keeps its readable column here.
      Box(Modifier.fillMaxSize().padding(horizontal = com.yaz.dialer.navigation.LocalReadableInset.current)) {
        if (!allowed) {
            // Each empty state one line and its one action, on the kit's EmptyZone (an empty message draws nothing), as
            // Frontr's views say only their state (requests.md point 42; Suite U2).
            EmptyZone(
                title = "Contacts not allowed",
                message = "",
                icon = AppIcons.Person,
                actionLabel = "Allow",
                onAction = ask,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            return
        }
        when {
            // Until the first read is back, the mark as Recents shows it while the call log loads; "No contacts yet"
            // only once it is back and empty, as LineageOS Dialer's ContactsFragment shows its empty view only in
            // onLoadFinished (Apache-2.0, The Android Open Source Project).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
            entries == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
            // Empty, the model's action under its line: "Create new contact" opens the system's new contact screen
            // through DialerUtils' door, a toast when no contacts app takes it (onEmptyViewActionButtonClicked, point 125).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
            // not ported: onLoadFinished's else branch (the list below), fastScroller.setup (in app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#ContactsScreen)
            people.isEmpty() -> EmptyZone(
                title = "No contacts yet",
                message = "",
                icon = AppIcons.Person,
                actionLabel = "Create new contact",
                onAction = { NumberActions.startActivityWithErrorToast(context, getNewContactIntent(), ADD_CONTACT_NOT_AVAILABLE) },
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            // A typed search that finds no one, once the cursor is back.
            query.isNotBlank() && shown != null && shown.cursor.getCount() == 0 -> EmptyZone(
                title = "No one found",
                message = "",
                icon = AppIcons.Search,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            else -> Box(Modifier.fillMaxSize()) {
                // A long list gets the letters at its edge to jump through it, as the tab's list did before
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#L146-L196
                // The fast scroller only when the list holds more than it shows, as the model's layout manager decides it
                // once its children are laid out (Apache-2.0, The Android Open Source Project): the items shown read from
                // the list's last layout; before the first layout nothing is shown yet, so no rail.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLayoutChildren
                // The list's own state scrolls the headers.
                // not ported: setOnScrollChangeListener (in app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#ContactsScreen)
                val itemsShown by remember(list) {
                    derivedStateOf {
                        val visible = list.layoutInfo.visibleItemsInfo
                        if (visible.isEmpty()) Int.MAX_VALUE else visible.last().index - visible.first().index + 1
                    }
                }
                val rail = query.isBlank() && adapter.getItemCount() > itemsShown
                val scope = rememberCoroutineScope()
                // The list keeps no room for a rail it does not show: the rows centred in the window as every tab's, the
                // end PageGutter from the edge (the start at the window's edge, the capsule begins 56 dp in), the model's click_target layout_marginEnd row_end_margin (16 dp).
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/contact_row.xml#click_target
                // With the rail, the rows end where its touch strip begins when that is wider, the strip's width as
                // measured (LetterRail's onTouchTargetWidth), so a touch on a row is the row's and a touch on the strip
                // the rail's, as the model's FastScroller takes only the touches inside its target.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/FastScroller.java#onTouchEvent
                var touchTargetWidth by remember { mutableIntStateOf(0) }
                val railRoom = if (rail) with(LocalDensity.current) { touchTargetWidth.toDp() } else 0.dp
                // The rail's side as FlorisBoard's ImeUi reads its one-handed side: at the end for END (a right hand), at
                // the start for START (Settings' Left-handed), its room kept on that side.
                // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
                // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
                // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                val motionScheme = MaterialTheme.motionScheme
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (oneHandedMode == OneHandedMode.START) railRoom else 0.dp,
                        end = maxOf(PageGutter, if (oneHandedMode == OneHandedMode.END) railRoom else 0.dp),
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding()
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // The adapter's rows by position, as the model's RecyclerView has onBindViewHolder bind each one it
                    // shows: the add row first, then each contact's view holder bound, its header shown on its letter's
                    // first row only, its tile one of the letter's segmented group, a list spacing above each group.
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#L138-L142
                    // Each row moves in place when the search changes the list, keyed by its contact's id
                    // (getItemKey), by LazyItemScope's animateItem on the theme's MotionScheme.expressive() specs, as
                    // Recents' rows: the fades on defaultEffectsSpec, the move on defaultSpatialSpec (Apache-2.0, The
                    // Android Open Source Project).
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
                    // not ported: animateItem (platform: Compose's own modifier, called with the scheme's specs)
                    items(adapter.getItemCount(), key = { position -> adapter.getItemKey(position) }) { position ->
                      Box(Modifier.animateItem(
                          fadeInSpec = motionScheme.defaultEffectsSpec(),
                          placementSpec = motionScheme.defaultSpatialSpec(),
                          fadeOutSpec = motionScheme.defaultEffectsSpec()
                      )) {
                        if (adapter.getItemViewType(position) == ADD_CONTACT_VIEW_TYPE) {
                            AddContactViewHolder(top = LIST_GAP)
                        } else {
                            val contactViewHolder = remember(adapter, position) {
                                ContactViewHolder().also { adapter.onBindViewHolder(it, position) }
                            }
                            val (index, count) = remember(adapter, position) { adapter.getSegment(position) }
                            val person = shown?.people?.get(contactViewHolder.contactId)
                            if (person != null) {
                                PersonLine(
                                    contactViewHolder, person, segmentedShape(index, count),
                                    top = if (index == 0) LIST_GAP else SegmentedGap,
                                    onOpen = { onOpenNumber(person.number) }
                                )
                            }
                        }
                      }
                    }
                }
                if (rail) {
                    LetterRail(
                        letters = adapter.getHeaders(),
                        onLetter = { letter -> scope.launch { list.scrollToItem(adapter.getPositionForHeader(letter)) } },
                        onTouchTargetWidth = { touchTargetWidth = it },
                        modifier = Modifier
                            .align(if (oneHandedMode == OneHandedMode.START) Alignment.CenterStart else Alignment.CenterEnd)
                            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    )
                }
            }
        }
      }
}

/** The space above each letter's group of rows, and above the add row (add_contact_row's layout_marginTop). */
private val LIST_GAP = 8.dp

// A row's sizes, the model's contactsfragment dimens (Apache-2.0, The Android Open Source Project): header_width,
// row_height, row_start_padding, row_top_bottom_padding, text_padding_start, text_padding_end; photo_size is
// ItemLeadingAvatarSize, row_end_margin (16 dp) PageGutter, wider where the rail's touch strip is, measured (railRoom).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/values/dimens.xml
private val HEADER_WIDTH = 56.dp
private val ROW_HEIGHT = 56.dp
private val ROW_START_PADDING = 16.dp
private val ROW_TOP_BOTTOM_PADDING = 8.dp
private val TEXT_PADDING_START = 16.dp
private val TEXT_PADDING_END = 8.dp

/**
 * The face of a person in a list, one size in every list of the app (Recents, Contacts): Material 3's list item
 * leading avatar, ListTokens.ItemLeadingAvatarSize, 40 dp (the tokens are internal to material3, so its value here),
 * the model's photo_size too.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ListTokens.kt#ItemLeadingAvatarSize
 */
internal val ItemLeadingAvatarSize = 40.0.dp

/**
 * The type of header inserted at position 0 of the list: none, or the row that adds a contact (the tab's). Ported from
 * LineageOS Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsFragment.java#Header
 */
internal object Header {
    const val NONE = 0

    /** Header that allows the user to add a new contact. */
    const val ADD_CONTACT = 1
}

// The different row view types shown by the adapter.
internal const val UNKNOWN_VIEW_TYPE = 0
internal const val ADD_CONTACT_VIEW_TYPE = 1
internal const val CONTACT_VIEW_TYPE = 2

/**
 * List adapter for the union of all contacts associated with every account on the device: position 0 the add contact
 * row when the tab asks for it, then one row per contact of the cursor, each bound by onBindViewHolder, a row's header
 * shown only on the first row of its sublist. Ported from LineageOS Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#onBindViewHolder
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#getItemViewType
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#getItemCount
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactsAdapter.java#getHeaderString
 * not ported: ContactPhotoManager, loadDialerThumbnailOrPhoto, description_quick_contact_for (the row's photo is the app's ContactAvatar of the phone book's display photo, read with the row's name)
 * What the Compose list asks besides what RecyclerView asks an adapter: a key per row, a row's place in its letter's
 * segmented group, the headers for the letter rail and the position where each one starts.
 */
internal class ContactsAdapter(private val cursor: ContactsCursor?, private val header: Int) {

    private val rows: List<ContactRow> = cursor?.rows.orEmpty()

    // List of contact sublist headers.
    private val headers: Array<String> = cursor?.headers ?: emptyArray()

    // Number of contacts that correspond to each header in headers.
    private val counts: IntArray = cursor?.counts ?: IntArray(0)

    // The rows of the cursor start one position down when the header is inserted.
    private val offset = if (header != Header.NONE) 1 else 0

    fun onBindViewHolder(contactViewHolder: ContactViewHolder, position: Int) {
        var cursorPosition = position
        if (header != Header.NONE) {
            cursorPosition--
        }
        val row = rows[cursorPosition]
        val name = row.displayName
        val header = getHeaderString(position)
        val contactUri = row.contactUri

        // Always show the view holder's header if it's the first item in the list. Otherwise, compare it to the
        // previous element and only show the anchored header if the row elements fall into the same sublists.
        val showHeader = position == 0 || header != getHeaderString(position - 1)
        contactViewHolder.bind(header, name, contactUri, row.contactId, showHeader)
    }

    /** ADD_CONTACT_VIEW_TYPE when the adapter was made with Header.ADD_CONTACT and the position is 0, else CONTACT_VIEW_TYPE. */
    fun getItemViewType(position: Int): Int {
        if (header != Header.NONE && position == 0) {
            return ADD_CONTACT_VIEW_TYPE
        }
        return CONTACT_VIEW_TYPE
    }

    fun getItemCount(): Int {
        var count = cursor?.getCount() ?: 0
        // Manually insert the header if one exists.
        if (header != Header.NONE) {
            count++
        }
        return count
    }

    fun getHeaderString(position: Int): String {
        var at = position
        if (header != Header.NONE) {
            if (at == 0) {
                return "+"
            }
            at--
        }

        var index = -1
        var sum = 0
        // The model walks past the counts when they add up to fewer rows than the cursor holds (updateCursor logs it);
        // the walk stops at the last header instead.
        while (sum <= at && index + 1 < counts.size) {
            sum += counts[++index]
        }
        return headers.getOrElse(index) { "" }
    }

    /** A key per row for the Compose list: the add row's, else its contact's id. */
    fun getItemKey(position: Int): Any =
        if (getItemViewType(position) == ADD_CONTACT_VIEW_TYPE) "add" else "person/" + rows[position - offset].contactId

    /** The row's index in its header's sublist and the sublist's count: its tile's corners (segmentedShape). */
    fun getSegment(position: Int): Pair<Int, Int> {
        val at = position - offset
        var sum = 0
        for (count in counts) {
            if (at < sum + count) {
                return (at - sum) to count
            }
            sum += count
        }
        return 0 to 1
    }

    /** The headers, the letter rail's letters. */
    fun getHeaders(): List<String> = headers.toList()

    /** The position of a header's first row, where the letter rail scrolls to. */
    fun getPositionForHeader(headerString: String): Int {
        var sum = offset
        for (index in headers.indices) {
            if (headers[index] == headerString) {
                return sum
            }
            sum += counts[index]
        }
        return 0
    }
}

/**
 * View holder for a contact: the header text, the name, the contact's uri and id and whether the header shows, as bind
 * sets them; PersonLine draws them, the header kept in its column when hidden (View.INVISIBLE). Ported from LineageOS
 * Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/ContactViewHolder.java#bind
 * not ported: Assert.checkArgument (a crash on an empty name: the loader's selection already leaves a missing one out)
 * not ported: getPhoto, getHeader, getHeaderView (the views' getters: PersonLine reads the holder's values), onClick (the row's tap is PersonLine's, the number page as before)
 */
internal class ContactViewHolder {
    var headerText: String = ""
        private set
    var name: String = ""
        private set
    var contactUri: Uri? = null
        private set
    var contactId: Long = 0
        private set
    var showHeader: Boolean = false
        private set

    /**
     * Binds the ViewHolder with relevant data: headerText populates the header view, displayName the name view,
     * contactUri is the contact's, showHeader whether the header view is shown.
     */
    fun bind(headerText: String, displayName: String, contactUri: Uri?, contactId: Long, showHeader: Boolean) {
        this.contactUri = contactUri
        this.contactId = contactId
        this.headerText = headerText
        name = displayName
        this.showHeader = showHeader
    }
}

/** The cursor the tab shows, and each of its rows' person from the phone book by contact id. */
internal class ShownContacts(val cursor: ContactsCursor, val people: Map<Long, Person>)

/**
 * The cursor's rows the tab shows: those whose contact the phone book holds (numbers, photo, look), named as the
 * cursor names them, and while a search is typed those People.search finds, as the tab searched its people before.
 * Each header keeps the count of its rows left and a header left with none goes, as the contacts provider counts each
 * label's rows of the query it answers (getFastScrollingIndexExtras, Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_providers_ContactsProvider/lineage-23.0/src/com/android/providers/contacts/ContactsProvider2.java#L8472-L8483
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#L105-L106
 */
internal fun shownCursor(cursor: ContactsCursor, people: List<Person>, query: String): ShownContacts {
    val byId = people.associateBy { it.id }
    val named = cursor.rows.mapNotNull { row -> byId[row.contactId]?.copy(name = row.displayName) }
    val found = People.search(named, query).associateBy { it.id }
    val rows = ArrayList<ContactRow>(found.size)
    val labels = ArrayList<String>()
    val counts = ArrayList<Int>()
    var at = 0
    for (i in cursor.headers.indices) {
        var count = 0
        repeat(cursor.counts.getOrElse(i) { 0 }) {
            val row = cursor.rows.getOrNull(at++)
            if (row != null && row.contactId in found) {
                rows += row
                count++
            }
        }
        if (count > 0) {
            labels += cursor.headers[i]
            counts += count
        }
    }
    return ShownContacts(ContactsCursor(rows, labels.toTypedArray(), counts.toIntArray()), found)
}

/**
 * One contact's row, the model's contact_row.xml: the header in its column at the start (header.xml: the letter, bold in
 * the accent colour, centred, kept with its width but unseen on the other rows of its letter), then the click target,
 * the photo and the name, here one tile of its letter's segmented group (the kit's segmentedShape). The name wraps whole
 * on the lines it needs where the model ellipsizes it (the kit's WholeText, as in the rest of the app). A tap opens the
 * calls with them; held, the menu as before: Call (which number first asked when there are several), Send a message,
 * Open in Contacts. Ported from LineageOS Dialer (Apache-2.0, The Android Open Source Project) and the tab's row before:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/contact_row.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/header.xml
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#PersonLine
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PersonLine(contactViewHolder: ContactViewHolder, person: Person, shape: Shape, top: Dp, onOpen: () -> Unit, saved: Boolean = true) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val menu = rememberPillMenu()
    var choosing by remember { mutableStateOf(false) }
    fun call() {
        // Several numbers: which one, asked first.
        if (person.numbers.size > 1) {
            haptics.tick()
            choosing = true
            return
        }
        haptics.firm()
        if (!Dialing.call(context, person.number)) dial.open(person.number)
    }
    if (choosing) {
        NumberChooser(person, onDismiss = { choosing = false }) { number ->
            choosing = false
            haptics.firm()
            if (!Dialing.call(context, number)) dial.open(number)
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = top)
    ) {
        // The header column: header_width wide at least, the row's height at least, the letter centred in it; hidden,
        // it keeps its width and leaves TalkBack's reading, as a view INVISIBLE.
        Box(Modifier.widthIn(min = HEADER_WIDTH).heightIn(min = ROW_HEIGHT), contentAlignment = Alignment.Center) {
            Text(
                contactViewHolder.headerText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = if (contactViewHolder.showHeader) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }
            )
        }
        Box(Modifier.weight(1f).then(menu.tracker)) {
            ZoneSurface(
                shape = shape,
                modifier = Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).clip(shape).combinedClickable(
                    onClickLabel = "Open",
                    onLongClickLabel = "More",
                    onClick = {
                        haptics.tick()
                        onOpen()
                    },
                    onLongClick = menu::open
                )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = ROW_START_PADDING, top = ROW_TOP_BOTTOM_PADDING, bottom = ROW_TOP_BOTTOM_PADDING)
                ) {
                    ContactAvatar(contactViewHolder.name, person.photo, ItemLeadingAvatarSize, look = person.look)
                    WholeText(
                        contactViewHolder.name,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f).padding(start = TEXT_PADDING_START, end = TEXT_PADDING_END)
                    )
                }
            }
            // A video call after Call, as the Favorites tab's (SpeedDialUiItem's getDefaultVideoChannel: none for a
            // person of several numbers; else Recents' rule asked when the menu opens, the carrier presence alone).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/loader/SpeedDialUiItem.java#getDefaultVideoChannel
            // not ported: getDefaultVideoChannel's channel list (the app keeps no default channel nor a video channel per number)
            val callLogCache = remember { CallLogCache(context) }
            val videoChannel = remember(menu.shown, person.numbers) {
                menu.shown && person.numbers.size == 1 &&
                    isVideoCallButtonVisible(context, person.number, false, isVideoShown = false, accountHandle = null, callLogCache = callLogCache)
            }
            // A row whose intent no app answers is not listed, as PersonActions hides its tiles (point 127): asked when
            // the menu opens, through NumberActions' intents and isIntentRegistered.
            // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions
            // not ported: PersonActions' tiles, their flow and sizes (in app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions)
            val canMessage = remember(menu.shown, person.number) {
                menu.shown && NumberActions.isIntentRegistered(context, NumberActions.messageIntent(person.number))
            }
            val canContact = remember(menu.shown, person.number, saved, person.id) {
                menu.shown && NumberActions.isIntentRegistered(
                    context,
                    if (saved) NumberActions.openIntent(person.id) else NumberActions.addIntent(person.number)
                )
            }
            PillMenu(
                menu,
                listOfNotNull(
                    PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, customColors().answer.accent) { call() },
                    if (videoChannel) PillItem(AppIcons.Videocam, "Video call", PillMotion.BOUNCE) {
                        haptics.firm()
                        if (!placeVideoCall(context, person.number)) dial.open(person.number)
                    } else null,
                    if (canMessage) PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, person.number) } else null,
                    if (!saved && canContact) PillItem(AppIcons.PersonAdd, "Add to contacts", PillMotion.BOUNCE) { NumberActions.addContact(context, person.number) } else null,
                    if (saved && canContact) PillItem(AppIcons.Person, "Open in Contacts", PillMotion.BOUNCE) { NumberActions.openContact(context, person.id) } else null
                )
            )
        }
    }
}

/**
 * The add contact row, first in the list, as add_contact_row.xml lays it: the header column left empty, the add-person
 * icon in the photo's place tinted as the icons, "Create new contact" where the names stand, one tile of its own. Its
 * click opens the system's new contact screen, or says in a toast that no contacts app takes it. Ported from LineageOS
 * Dialer (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/AddContactViewHolder.java#onClick
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contactsfragment/res/layout/add_contact_row.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/widget/res/values/strings.xml
 */
@Composable
private fun AddContactViewHolder(top: Dp) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    fun onClick() {
        haptics.tick()
        NumberActions.startActivityWithErrorToast(context, getNewContactIntent(), ADD_CONTACT_NOT_AVAILABLE)
    }
    val shape = segmentedShape(0, 1)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(top = top)
    ) {
        // layout_marginStart="@dimen/header_width": the header column, empty on this row.
        Spacer(Modifier.width(HEADER_WIDTH))
        ZoneSurface(
            shape = shape,
            modifier = Modifier.weight(1f).heightIn(min = ROW_HEIGHT).clip(shape).clickable(role = Role.Button) { onClick() }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = ROW_START_PADDING, top = ROW_TOP_BOTTOM_PADDING, bottom = ROW_TOP_BOTTOM_PADDING)
            ) {
                Box(Modifier.size(ItemLeadingAvatarSize), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                WholeText(
                    "Create new contact",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(start = TEXT_PADDING_START, end = TEXT_PADDING_END)
                )
            }
        }
    }
}

/**
 * The system's screen for a new contact, IntentUtil's (Apache-2.0, The Android Open Source Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/IntentUtil.java#getNewContactIntent
 */
private fun getNewContactIntent(): Intent =
    Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

/** The model's add_contact_not_available, the toast when no contacts app takes the new contact. */
private const val ADD_CONTACT_NOT_AVAILABLE = "No contacts app available"

/**
 * A contact with several numbers: the one to call, chosen on a pane of glass. Each option as DisambigDialog's
 * insertOption binds a channel: its [label] (speed_dial_label, the number's type) and its number (speed_dial_number),
 * one capsule per number; [title] names what the pick does (Speed dial's own, or a call).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/DisambigDialog.java#insertOptions
 * A voice number only; the pick is stored or called by the caller (Speed dial, a contact's call).
 * not ported: onVideoOptionClicked, rememberThisChoice, setDefaultChannel (point 116)
 */
@Composable
fun NumberChooser(
    person: Person,
    onDismiss: () -> Unit,
    title: String = "Call ${person.name}",
    label: (PhoneEntry) -> String = { "" },
    onPick: (String) -> Unit
) {
    val context = LocalContext.current
    val channels = person.numbers.distinctBy { it.number }
    // Glass capsules, one per number: Modules' ChoiceDialog (SMS's commit 8de995b is the model); a tap picks and closes.
    ChoiceDialog(
        title = title,
        icon = AppIcons.Call,
        options = channels.map { channel ->
            channel.number to listOf(label(channel), Numbers.format(context, channel.number)).filter { it.isNotEmpty() }.joinToString(", ")
        },
        onPick = onPick,
        onDismiss = onDismiss
    )
}
