package com.yaz.dialer.feature.contacts

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.Manifest
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.ui.component.ChoiceDialog
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.Person
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.feature.main.LocalTabScroll
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.ui.theme.customColors
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.koin.compose.koinInject

/**
 * Everyone in the phone's contacts who has a number, A to Z under their
 * letter, with a search on top: a way to call, not a second contacts app.
 * The green phone calls, a tap opens the calls with them, a long press
 * offers the rest; making or changing a contact opens the Contacts app.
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
    }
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
    val ask = rememberPermissionAsk(
        arrayOf(Manifest.permission.READ_CONTACTS),
        title = "Contacts are off",
        message = "Allow Contacts for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { allowed = book.canRead() }
    LaunchedEffect(allowed) { if (allowed) book.refresh() }
    val people = remember(entries) { People.of(entries.orEmpty()) }
    val shown = remember(people, query) { People.search(people, query) }
    val context = LocalContext.current
    val list = rememberLazyListState()
    // The scroll state goes up to MainTabs: the header's drag and the dock's drag scroll this list.
    val handUp = LocalTabScroll.current
    LaunchedEffect(list) { handUp?.invoke(list) }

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
            people.isEmpty() -> EmptyZone(
                title = "No contacts yet",
                message = "",
                icon = AppIcons.Person,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            shown.isEmpty() -> EmptyZone(
                title = "No one found",
                message = "",
                icon = AppIcons.Search,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            else -> Box(Modifier.fillMaxSize()) {
                val groups = remember(shown) { shown.groupBy { initialOf(it.name) } }
                // A long list gets the letters at its edge to jump through it.
                val rail = query.isBlank() && shown.size >= RAIL_FROM
                val scope = rememberCoroutineScope()
                // The list never resizes: the rail's room is kept on both sides whether the letters show or not, so the
                // cards stay centred under the title and a typed letter moves nothing, as LineageOS Dialer's list keeps
                // match_parent while its FastScroller is drawn over it, shown or gone (Apache-2.0, The Android Open
                // Source Project).
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/contactsfragment/res/layout/fragment_contacts.xml
                // The first row one list spacing under the header, as every row under the one above it.
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = RAIL_ROOM, end = RAIL_ROOM, top = padding.calculateTopPadding() + LIST_GAP, bottom = padding.calculateBottomPadding()),
                    verticalArrangement = Arrangement.spacedBy(LIST_GAP),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    groups.forEach { (letter, group) ->
                        item(key = "letter/$letter") {
                            // The letter on the cards' gutter: it starts where their face starts.
                            Text(
                                letter,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = CARD_CONTENT_START, top = 10.dp)
                            )
                        }
                        items(group, key = { "person/${it.id}" }) { person ->
                            PersonLine(person, onOpen = { onOpenNumber(person.number) })
                        }
                    }
                }
                if (rail) {
                    LetterRail(
                        letters = groups.keys.toList(),
                        onLetter = { letter ->
                            var at = 0
                            for ((l, group) in groups) {
                                if (l == letter) break
                                at += 1 + group.size
                            }
                            scope.launch { list.scrollToItem(at) }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    )
                }
            }
        }
      }
}

/** From this many contacts, the letters stand at the edge of the list. */
private const val RAIL_FROM = 12

/**
 * The list's room on each side: the letter rail's (its 28 dp letters and 6 dp from the edge) with a gap, shown or not.
 * The rail's 48 dp touch lies over the list's end and spills 8 dp onto the cards' end padding (LetterRail).
 */
private val RAIL_ROOM = 40.dp

/** The space between the list's rows, and above its first one. */
private val LIST_GAP = 8.dp

/** Where a card's content starts inside it: its face, and the letters over the cards. */
private val CARD_CONTENT_START = 14.dp

/**
 * The face of a person in a list, one size in every list of the app (Recents, Contacts): Material 3's list item
 * leading avatar, ListTokens.ItemLeadingAvatarSize, 40 dp (the tokens are internal to material3, so its value here).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ListTokens.kt#ItemLeadingAvatarSize
 */
internal val ItemLeadingAvatarSize = 40.0.dp

/** The letter a name files under; digits and signs under #. */
private fun initialOf(name: String): String =
    People.plain(name).firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersonLine(person: Person, onOpen: () -> Unit, subtitle: String? = null, saved: Boolean = true) {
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
    Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().then(menu.tracker)) {
        // A card on the page: Material 3's extra large corner (ShapeDefaults,
        // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
        val shape = ShapeDefaults.ExtraLarge
        ZoneSurface(
            shape = shape,
            modifier = Modifier.fillMaxWidth().clip(shape).combinedClickable(
                onClickLabel = "Open",
                onLongClickLabel = "More",
                onClick = {
                    haptics.tick()
                    onOpen()
                },
                onLongClick = menu::open
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = CARD_CONTENT_START, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
                ContactAvatar(person.name, person.photo, ItemLeadingAvatarSize, look = person.look)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    // The name wraps whole on the lines it needs, never cut nor ellipsised, the card growing in height:
                    // the kit's WholeText, as Frontr's folder rows let their name wrap.
                    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WholeText(person.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                        if (person.starred) {
                            Spacer(Modifier.width(6.dp))
                            Icon(AppIcons.Star, contentDescription = "Favorite", tint = customColors().star.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                    subtitle?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                // The call circle as large as Material's minimum target, so the whole target is the circle's own: a touch
                // beside a smaller one would land on the card first.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt#LocalMinimumInteractiveComponentSize
                ZoneSurface(shape = CircleShape, onClick = ::call, modifier = Modifier.size(LocalMinimumInteractiveComponentSize.current)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Call, contentDescription = "Call", tint = customColors().answer.accent)
                    }
                }
            }
        }
        PillMenu(
            menu,
            listOfNotNull(
                PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, customColors().answer.accent) { call() },
                PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, person.number) },
                if (!saved) PillItem(AppIcons.PersonAdd, "Add to contacts", PillMotion.BOUNCE) { NumberActions.addContact(context, person.number) } else null,
                if (saved) PillItem(AppIcons.Person, "Open in Contacts", PillMotion.BOUNCE) { NumberActions.openContact(context, person.id) } else null
            )
        )
    }
}

/** A contact with several numbers: the one to call, chosen on a pane of glass. */
@Composable
fun NumberChooser(person: Person, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    // Glass capsules, one per number: Modules' ChoiceDialog (SMS's commit 8de995b is the model); a tap picks and closes.
    ChoiceDialog(
        title = "Call ${person.name}",
        icon = AppIcons.Call,
        options = person.numbers.distinctBy { it.number }.map { it.number to Numbers.format(context, it.number) },
        onPick = onPick,
        onDismiss = onDismiss
    )
}
