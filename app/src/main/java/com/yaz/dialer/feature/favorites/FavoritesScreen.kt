package com.yaz.dialer.feature.favorites

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.WorkerThread
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.rememberPermissionAsk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.core.calllog.Frequents
import com.yaz.dialer.core.shortcuts.ShortcutRefresher
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.yaz.dialer.feature.recents.CardRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.Person
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.core.call.isVideoCallButtonVisible
import com.yaz.dialer.core.call.placeVideoCall
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.feature.contacts.NumberChooser
import com.yaz.dialer.feature.dialpad.allContactsGroupPermissionsUsedInDialer
import com.yaz.dialer.feature.dialpad.getPermissionsCurrentlyDenied
import com.yaz.dialer.feature.dialpad.hasContactsWritePermissions
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yaz.dialer.feature.main.LocalTabScroll
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * The people called in one tap: the favourites as large drops of glass,
 * then the people called most these last weeks, saved or not.
 * The header and the search belong to MainTabs (one for the three tabs, as Fossify Phone's
 * https://github.com/FossifyOrg/Phone activity_main.xml main_menu): this tab filters with its [query] and
 * draws under the header by [padding], as Contacts' Page(...).
 */
@Composable
fun FavoritesScreen(
    query: String, padding: PaddingValues, onOpenNumber: (String) -> Unit,
    // The phone's contacts and call log as the stores read them, each null until its first read is back (the call log
    // read as nothing when it is not allowed); a screenshot test gives fixed ones here, the phone's stores being empty on
    // the JVM, as Contacts' ListScreen takes `all`.
    entries: List<com.yaz.dialer.core.dial.PhoneEntry>? = koinInject<PhoneBook>().let { b ->
        b.entries.collectAsState().value.takeIf { b.loaded.collectAsState().value }
    },
    calls: List<com.yaz.dialer.core.calllog.CallEntry>? = koinInject<CallHistory>().let { h ->
        h.entries.collectAsState().value.takeIf { h.loaded.collectAsState().value || !h.canRead() }
    },
    // The tabs' search is open: the list shows at its start, as the model opens its search as a new list at its top.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    searchOpen: Boolean = false
) {
    val book: PhoneBook = koinInject()
    val history: CallHistory = koinInject()
    val settings: SettingsStore = koinInject()
    LaunchedEffect(Unit) {
        book.refresh()
        history.refresh()
    }
    val prefs by settings.settings.collectAsState()
    val people = remember(entries) { People.of(entries.orEmpty()) }
    val favorites = remember(people) { people.filter { it.starred } }
    val frequents = remember(calls, people, prefs.frequentsClearedAt) {
        Frequents.of(calls.orEmpty(), people, System.currentTimeMillis(), clearedAt = prefs.frequentsClearedAt)
    }
    val context = LocalContext.current
    val haptics = rememberHaptics()
    // The model's two launchers: the Contacts permission asked from its empty view, and the number picked for "Add
    // favorite", its contact then starred (addFavoriteLauncher: RESULT_OK with a uri, starContact, the list read again).
    // The permission is read in the screen as the Contacts tab reads it, again on each return.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#showContactsPermissionEmptyContentView
    // not ported: updateSpeedDialItemsOnResume, speedDialLoaderListener (platform: the phone book's flow redraws it), the throwable rethrown (platform: a failed star leaves the list as it is)
    var hasContactsReadPermissions by remember { mutableStateOf(book.canRead()) }
    LifecycleResumeEffect(Unit) {
        hasContactsReadPermissions = book.canRead()
        onPauseOrDispose { }
    }
    // The contacts group asked whole, its denied ones only (the read for the lists, the write for the star): the
    // model's SpeedDialContactPermissionEmptyViewListener; the read alone decides the list.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onEmptyViewActionButtonClicked
    // not ported: Assert.checkArgument (platform: the ask shows only while the read is denied), LogUtil.i (platform: no personal data in logs)
    val deniedPermissions = getPermissionsCurrentlyDenied(context, allContactsGroupPermissionsUsedInDialer)
    val contactPermissionLauncher = rememberPermissionAsk(
        deniedPermissions,
        title = "Contacts are off",
        message = "Allow Contacts for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { hasContactsReadPermissions = book.canRead() }
    LaunchedEffect(hasContactsReadPermissions) { if (hasContactsReadPermissions) book.refresh() }
    val scope = rememberCoroutineScope()
    val addFavoriteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null && data.data != null) {
            val contactUri = data.data!!
            scope.launch {
                withContext(Dispatchers.IO) { starContact(context, contactUri) }
                book.refresh()
            }
        }
    }
    // The model's SpeedDialNoContactsEmptyViewListener: the number picked on Phone.CONTENT_URI, its contact then starred.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#L619-L622
    fun onAddFavorite() {
        val intent = Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)
        try {
            addFavoriteLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, NumberActions.activity_not_available, Toast.LENGTH_SHORT).show()
        }
    }
    // The star needs the write: an install that held the read alone asks the group's denied ones first (Android grants
    // the write inside the group without a dialog), the pick opening once granted; refused, the same refused ask.
    val addFavoritePermissionLauncher = rememberPermissionAsk(
        deniedPermissions,
        title = "Contacts are off",
        message = "Allow Contacts for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { if (hasContactsWritePermissions(context)) onAddFavorite() }
    // ClearFrequentsDialog.show, from the frequents' heading.
    var showClearFrequents by remember { mutableStateOf(false) }
    if (showClearFrequents) ClearFrequentsDialog(settings, onDismissRequest = { showClearFrequents = false })

    // The launcher's shortcuts of the favourites, refreshed when the tab leaves the screen, as LineageOS Dialer's
    // SpeedDialFragment does in onPause and onHiddenChanged (Apache-2.0, The Android Open Source Project). Not before
    // the phone book's first read: its favourites would read as none and every shortcut would go.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onHidden
    // not ported: updatePinnedPosition (the model's own speed dial database; the favourites keep the phone book's order)
    val speedDialUiItems by rememberUpdatedState(if (entries == null) null else favorites)
    LifecycleResumeEffect(Unit) {
        onPauseOrDispose {
            val items = speedDialUiItems
            // PermissionsUtil.hasContactsReadPermissions
            val hasContactsReadPermissions = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED
            if (items != null && hasContactsReadPermissions) {
                ShortcutRefresher.refresh(context, ShortcutRefresher.speedDialUiItemsToContactEntries(items))
            }
        }
    }

    // The query of the one search; a frequent number is found by its digits, a saved one by its name too.
    val shownFavorites = remember(favorites, query) { People.search(favorites, query) }
    val shownFrequents = remember(frequents, query) {
        if (query.isBlank()) frequents else {
            val digits = query.filter(Char::isDigit)
            frequents.filter { f ->
                f.person?.let { People.search(listOf(it), query).isNotEmpty() } == true ||
                    (digits.length >= 2 && f.number.filter(Char::isDigit).contains(digits))
            }
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The scroll state goes up to MainTabs: the header's drag and the dock's drag scroll this list.
    val handUp = LocalTabScroll.current
    LaunchedEffect(listState) { handUp?.invoke(listState) }
    // NewSearchFragment's onCreateView: the search list starts at its top, at its opening and at each query.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    LaunchedEffect(searchOpen, query) { if (searchOpen) listState.scrollToItem(0) }
    // Until both reads are back, the mark as Recents shows it while the call log loads; the empty state only once they
    // are back and empty, as LineageOS Dialer's ContactsFragment shows its empty view only in onLoadFinished
    // (Apache-2.0, The Android Open Source Project).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/contactsfragment/ContactsFragment.java#onLoadFinished
    // Contacts refused comes first, before the empty view, as the model's loadContacts asks
    // showContactsPermissionEmptyContentView before it loads: the Contacts tab's ask, one line and Allow (point 125).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#showContactsPermissionEmptyContentView
    // not ported: SpeedDialContactPermissionEmptyViewListener (in app/src/main/java/com/yaz/dialer/ui/component/PermissionHelp.kt#rememberPermissionAsk)
    if (!hasContactsReadPermissions) {
        EmptyZone(
            title = "Contacts not allowed",
            message = "",
            icon = AppIcons.Star,
            actionLabel = "Allow",
            onAction = contactPermissionLauncher,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
        return
    }
    if (entries == null || calls == null) {
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
        return
    }
    if (favorites.isEmpty() && frequents.isEmpty()) {
        // Each empty state one line and its one action, on the kit's EmptyZone (an empty message draws nothing), as
        // the model's no contacts view: "Add favorite" picks a number (ACTION_PICK on Phone.CONTENT_URI), its contact
        // then starred (point 125).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#maybeShowNoContactsEmptyContentView
        // not ported: SpeedDialNoContactsEmptyViewListener, emptyContentView (in app/src/main/java/com/yaz/dialer/ui/component/EmptyZone.kt#EmptyZone)
        EmptyZone(
            title = "No favorites yet",
            message = "",
            icon = AppIcons.Star,
            actionLabel = "Add favorite",
            onAction = {
                if (hasContactsWritePermissions(context)) onAddFavorite() else addFavoritePermissionLauncher()
            },
            modifier = Modifier.fillMaxSize().padding(padding)
        )
        return
    }
    if (shownFavorites.isEmpty() && shownFrequents.isEmpty()) {
        EmptyZone(
            title = "No one found",
            message = "",
            icon = AppIcons.Search,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
        return
    }
    // As many columns as fit, each tile at least 150 dp, a row per chunk whose tiles are as tall as the tallest (a name
    // wrapped whole makes its tile taller, its neighbours follow, the faces in one line): SMS's conversation grid,
    // columns from the width and rows of CardRow (Recents' CardRow, ported from it)
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#CardRow
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val gap = 12.dp
        val inner = minOf(maxWidth, 672.dp) - PageGutter * 2
        val columns = ((inner + gap) / (150.dp + gap)).toInt().coerceAtLeast(1)
        val cell = (inner - gap * (columns - 1)) / columns
        // Each row of tiles, and the heading, moves in place when the search changes the list, by LazyItemScope's
        // animateItem on the theme's MotionScheme.expressive() specs, as Recents' rows: the fades on defaultEffectsSpec,
        // the move on defaultSpatialSpec. A row's key is every tile it holds, by the contact's id or the number: a row
        // whose tiles stay keeps its key and slides to its new place; a row whose tiles change is another row, faded in
        // while the old one fades out (Apache-2.0, The Android Open Source Project).
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
        // not ported: animateItem (platform: Compose's own modifier, called with the scheme's specs)
        val motionScheme = MaterialTheme.motionScheme
        // The first row one list spacing under the header, as every row under the one above it.
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 672.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = padding.calculateTopPadding() + gap, bottom = padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            items(shownFavorites.chunked(columns), key = { row -> "fav/" + row.joinToString("/") { it.id.toString() } }) { row ->
                CardRow(row, cell, gap, id = { it.id }, modifier = Modifier.animateItem(
                    fadeInSpec = motionScheme.defaultEffectsSpec(),
                    placementSpec = motionScheme.defaultSpatialSpec(),
                    fadeOutSpec = motionScheme.defaultEffectsSpec()
                )) { person, m ->
                    val digit = prefs.speedDial.entries.firstOrNull { (_, n) -> person.numbers.any { T9.clean(n) == it.digits } }?.key
                    FavoriteTile(person, digit, onOpen = { onOpenNumber(person.number) }, modifier = m)
                }
            }
            if (shownFrequents.isNotEmpty()) {
                item(key = "frequent-heading") {
                    // The heading on the tiles' gutter: it starts where their content starts. Clear frequents once for
                    // the list, as the model's main menu holds it (menu_clear_frequents), shown only while there are
                    // frequents (setHasFrequents: showClearFrequents(hasFrequents)): this heading exists only then. A
                    // quiet Clear at its end, at its start Left-handed as FloatingTop lays its trailing action (point 128).
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#setHasFrequents
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/toolbar/res/menu/main_menu.xml#menu_clear_frequents
                    // not ported: the toolbar and its overflow menu (platform: the tabs have no overflow menu), menu_call_history, menu_helplines, settings (in app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrame)
                    val hasFrequents = shownFrequents.isNotEmpty()
                    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                    val clearFrequents: @Composable () -> Unit = {
                        if (hasFrequents) QuietButton(onClick = { showClearFrequents = true }) { Text("Clear") }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.animateItem(
                            fadeInSpec = motionScheme.defaultEffectsSpec(),
                            placementSpec = motionScheme.defaultSpatialSpec(),
                            fadeOutSpec = motionScheme.defaultEffectsSpec()
                        ).fillMaxWidth().padding(start = TILE_PADDING, top = 12.dp)
                    ) {
                        if (oneHandedMode == OneHandedMode.START) clearFrequents()
                        Text(
                            "Frequently called",
                            style = MaterialTheme.typography.titleSmall,
                            color = LocalGlass.current?.headingTint ?: MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        if (oneHandedMode == OneHandedMode.END) clearFrequents()
                    }
                }
                // Tiles in the same columns as the favourites, smaller: never cut, never off screen.
                items(shownFrequents.chunked(columns), key = { row -> "frequent/" + row.joinToString("/") { it.number } }) { row ->
                    CardRow(row, cell, gap, id = { it.number }, modifier = Modifier.animateItem(
                        fadeInSpec = motionScheme.defaultEffectsSpec(),
                        placementSpec = motionScheme.defaultSpatialSpec(),
                        fadeOutSpec = motionScheme.defaultEffectsSpec()
                    )) { frequent, m ->
                        FrequentTile(
                            name = frequent.person?.name ?: Numbers.format(context, frequent.number),
                            photo = frequent.person?.photo,
                            known = frequent.person != null,
                            calls = frequent.calls,
                            number = frequent.number,
                            onOpen = { onOpenNumber(frequent.number) },
                            modifier = m
                        )
                    }
                }
            }
        }
    }
}

/** Someone called often: a smaller tile of glass; a tap calls, a long press offers the rest (no swipe: it would fight the tabs' pager). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FrequentTile(name: String, photo: String?, known: Boolean, calls: Int, number: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // The press sinks the tile, a scale: the theme's fast spatial spring (Suite U19).
    val sink by animateFloatAsState(if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    val menu = rememberPillMenu()
    fun call() {
        haptics.firm()
        if (!Dialing.call(context, number)) dial.open(number)
    }
    // The tile fills its cell, as tall as its row (CardRow), its face and name from the top.
    Box(modifier.then(menu.tracker)) {
    // A tile on the page: Material 3's extra large corner (ShapeDefaults,
    // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
    val shape = ShapeDefaults.ExtraLarge
    ZoneSurface(
        shape = shape,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = sink
                scaleY = sink
            }
            .clip(shape)
            .combinedClickable(
                interactionSource = press,
                indication = null,
                onClickLabel = "Call",
                onLongClickLabel = "More",
                onClick = ::call,
                onLongClick = menu::open
            )
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize().padding(vertical = 12.dp, horizontal = TILE_PADDING)) {
            ContactAvatar(if (known) name else null, photo, 48.dp, look = com.yaz.dialer.ui.component.rememberLook(number).value)
            Spacer(Modifier.height(8.dp))
            // The name wraps whole, never cut nor ellipsised, the tile growing in height: the kit's WholeText, as
            // Frontr's folder rows let their name wrap.
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
            WholeText(name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(
                if (calls == 1) "1 call" else "$calls calls",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    // A suggested contact's video call, after its voice call as SpeedDialFragment's onOverFlowMenuClicked adds its video
    // module: Recents' rule asked when the menu opens (no call log row: the carrier presence alone), placed as a video
    // call (placeVideoCall); without the call permission the number waits in the dialpad, as call().
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onOverFlowMenuClicked
    // not ported: onOverFlowMenuClicked's other modules (voice call, sms, divider, star, contact info: this menu's own items)
    val callLogCache = remember { CallLogCache(context) }
    val videoChannel = remember(menu.shown, number) {
        menu.shown && isVideoCallButtonVisible(context, number, false, isVideoShown = false, accountHandle = null, callLogCache = callLogCache)
    }
    // A row whose intent no app answers is not listed, as PersonActions hides its tiles (point 127): asked when the
    // menu opens, through NumberActions' intents and isIntentRegistered. Clear frequents is the list's, at its heading.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions
    // not ported: PersonActions' tiles, their flow and sizes (in app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions)
    val canMessage = remember(menu.shown, number) {
        menu.shown && NumberActions.isIntentRegistered(context, NumberActions.messageIntent(number))
    }
    val canAdd = remember(menu.shown, number, known) {
        menu.shown && !known && NumberActions.isIntentRegistered(context, NumberActions.addIntent(number))
    }
    PillMenu(
        menu,
        listOfNotNull(
            PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, customColors().answer.accent) { call() },
            if (videoChannel) PillItem(AppIcons.Videocam, "Video call", PillMotion.BOUNCE) {
                haptics.firm()
                if (!placeVideoCall(context, number)) dial.open(number)
            } else null,
            if (canMessage) PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, number) } else null,
            PillItem(AppIcons.Recents, "Calls", PillMotion.BOUNCE) { onOpen() },
            if (canAdd) PillItem(AppIcons.PersonAdd, "Add to contacts", PillMotion.BOUNCE) { NumberActions.addContact(context, number) } else null
        )
    )
    }
}

/** A favourite: their face large on a pane of glass. A tap calls them, a long press offers the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteTile(person: Person, speedDigit: Int?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val menu = rememberPillMenu()
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    // The press sinks the tile, a scale: the theme's fast spatial spring (Suite U19).
    val sink by animateFloatAsState(if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "sink")
    var choosing by remember { mutableStateOf(false) }
    fun call() {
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
    // The tile fills its cell, as tall as its row (CardRow), its face and name from the top.
    Box(modifier.then(menu.tracker)) {
        val shape = ShapeDefaults.ExtraLarge
        ZoneSurface(
            shape = shape,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = sink
                    scaleY = sink
                }
                .clip(shape)
                .combinedClickable(
                    interactionSource = press,
                    indication = null,
                    onClickLabel = "Call",
                    onLongClickLabel = "More",
                    onClick = ::call,
                    onLongClick = menu::open
                )
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize().padding(vertical = 22.dp, horizontal = TILE_PADDING)) {
                Box {
                    ContactAvatar(person.name, person.photo, 88.dp, look = person.look)
                    if (speedDigit != null) {
                        // The badge is 26 dp at least and grows with the digit's line (200 % font), kept round:
                        // measured with TextMeasurer (https://developer.android.com/develop/ui/compose/text/measure-text-layout).
                        val badgeStyle = MaterialTheme.typography.labelLarge
                        val measurer = rememberTextMeasurer()
                        val density = LocalDensity.current
                        val badge = remember(badgeStyle, density) {
                            val digit = measurer.measure("9", badgeStyle, softWrap = false, maxLines = 1).size
                            with(density) { maxOf(26.dp, maxOf(digit.width, digit.height).toDp() + 4.dp) }
                        }
                        ZoneSurface(shape = CircleShape, accent = true, modifier = Modifier.align(Alignment.BottomEnd).defaultMinSize(badge, badge)) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(speedDigit.toString(), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // The name wraps whole, never cut nor ellipsised (WholeText, as FrequentTile's above).
                WholeText(person.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        // A favourite's video call, as SpeedDialUiItem's getDefaultVideoChannel: none when the number is not settled (a
        // person of several numbers with no default, the model's null default channel); else Recents' rule asked when
        // the menu opens (no call log row: the carrier presence alone), placed as a video call (placeVideoCall).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onOverFlowMenuClicked
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/loader/SpeedDialUiItem.java#getDefaultVideoChannel
        // not ported: getDefaultVideoChannel's channel list (the app keeps no default channel nor a video channel per number)
        val callLogCache = remember { CallLogCache(context) }
        val videoChannel = remember(menu.shown, person.numbers) {
            menu.shown && person.numbers.size == 1 &&
                isVideoCallButtonVisible(context, person.number, false, isVideoShown = false, accountHandle = null, callLogCache = callLogCache)
        }
        // A row whose intent no app answers is not listed, as PersonActions hides its tiles (point 127).
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions
        // not ported: PersonActions' tiles, their flow and sizes (in app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions)
        val canMessage = remember(menu.shown, person.number) {
            menu.shown && NumberActions.isIntentRegistered(context, NumberActions.messageIntent(person.number))
        }
        val canOpen = remember(menu.shown, person.id) {
            menu.shown && NumberActions.isIntentRegistered(context, NumberActions.openIntent(person.id))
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
                PillItem(AppIcons.Recents, "Calls", PillMotion.BOUNCE) { onOpen() },
                // Favourites are set in Contacts (one job each): the menu opens the person there.
                if (canOpen) PillItem(AppIcons.Person, "Open in Contacts", PillMotion.BOUNCE) { NumberActions.openContact(context, person.id) } else null
            )
        )
    }
}

/**
 * Dialog that clears the frequently called list after confirming with the user: ClearFrequentsDialog.onCreateDialog,
 * its title, one line, Cancel and the confirmation, cancelable; drawn as Recents' "Clear call history?" by the kit's
 * ZoneAlertDialog (Material's AlertDialog and its slots), taps refused under another app's window. The okListener
 * keeps the time in the settings: Frequents.of counts only the calls after it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/ClearFrequentsDialog.java#onCreateDialog
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialog
 * https://github.com/213YaZ786/Dialer/blob/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#RecentsScreen
 * not ported: AlertDialog (Material's own, drawn by ZoneAlertDialog), RecentsScreen (only its "Clear call history?" dialog's buttons and refused taps), onCreateDialog (Compose draws the dialog while the screen holds it), show (the same), hasContactsReadPermissions (nothing of Contacts read or written), ProgressDialog, ExecutorService, the ContentResolver delete of DataUsageFeedback.DELETE_USAGE_URI (a usage table Android no longer feeds; Dialer's frequents come from the call log, which stays)
 */
@Composable
private fun ClearFrequentsDialog(settings: SettingsStore, onDismissRequest: () -> Unit) {
    val haptics = rememberHaptics()
    val okListener = {
        onDismissRequest()
        settings.update { it.copy(frequentsClearedAt = System.currentTimeMillis()) }
        haptics.done()
    }
    ZoneAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Clear frequently contacted?") },
        text = { Text("The list starts again from now, your call history stays.") },
        confirmButton = { BoldButton(filled = true, onClick = okListener) { Text("Clear") } },
        dismissButton = { QuietButton(onClick = onDismissRequest) { Text("Cancel") } },
        refuseObscuredTaps = true
    )
}

/**
 * Takes a contact uri from [Phone.CONTENT_URI] and updates [Phone.STARRED] to be true, if it isn't already:
 * SpeedDialUiItemMutator.starContact and its insertNewContactEntry, on the caller's IO thread; the star written through
 * the kit's NumberActions.star (Contacts' STARRED of the contact's id). A uri of another provider than Android's
 * contacts is refused, the picker being any app.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/loader/SpeedDialUiItemMutator.java#starContact
 * not ported: dialerFutureSerializer, backgroundExecutor (platform: a coroutine on Dispatchers.IO instead), getSpeedDialEntryDao().insert and loadSpeedDialUiItemsInternal (platform: no speed dial database, the phone book's list), SpeedDialUiItem.fromCursor (platform: only two columns read)
 */
@WorkerThread
private fun starContact(context: Context, contactUri: Uri) {
    if (contactUri.authority != ContactsContract.AUTHORITY) return
    // The star is a write of Contacts: without the write it is never tried (PermissionsUtil.hasContactsWritePermissions).
    if (!hasContactsWritePermissions(context)) return
    runCatching {
        context.contentResolver.query(contactUri, arrayOf(Phone.CONTACT_ID, Phone.STARRED), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use
            val contactId = cursor.getLong(0)
            // Star the contact if it isn't starred already.
            if (cursor.getInt(1) == 0) NumberActions.star(context, contactId, true)
        }
    }
}

/** A tile's room at its sides, where its content and the heading over the tiles start. */
private val TILE_PADDING = 10.dp
