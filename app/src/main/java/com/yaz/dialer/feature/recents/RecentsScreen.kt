package com.yaz.dialer.feature.recents

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import com.yaz.dialer.ui.component.TopActionSize
import android.telecom.PhoneAccountHandle
import android.text.TextUtils
import android.content.ContentUris
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.PathParser
import com.yaz.dialer.feature.dialpad.CallIntentBuilder
import com.yaz.dialer.feature.dialpad.CallSubjectDialog
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.yaz.dialer.core.calllog.CallLogQueryHandler
import com.yaz.dialer.data.calllog.PhoneAccountUtils
import com.yaz.dialer.data.calllog.TelecomUtil
import com.yaz.dialer.ui.component.MenuPill
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.SelectableDropdownMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.yaz.dialer.feature.contacts.ItemLeadingAvatarSize
import com.yaz.dialer.ui.component.BlockConfirm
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.isVideoCallButtonVisible
import com.yaz.dialer.core.call.placeVideoCall
import com.yaz.dialer.core.calllog.CallGroup
import com.yaz.dialer.core.calllog.CallGrouping
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.calllog.deleteSelectedItems
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.clickable
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.ui.component.SearchPill
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.R
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.data.contacts.PhoneBook
import androidx.compose.ui.res.stringResource
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.feature.main.LocalTabScroll
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.EmptyZone
import com.yaz.dialer.ui.component.FloatingPane
import com.yaz.dialer.ui.component.LoadingMark
import com.yaz.dialer.ui.component.NewDot
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneAlertDialog
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
import com.yaz.dialer.ui.component.rememberPillMenu
import com.yaz.dialer.ui.icon.AppIcons
import com.yaz.dialer.navigation.LocalReadableInset
import com.yaz.dialer.ui.component.SideDockClearance
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.koin.compose.koinInject

/**
 * The calls, newest first, day by day. A missed call not yet seen carries a
 * dot; the green phone calls back at once, a tap on the line opens the
 * number with all its calls, a long press offers the rest.
 * The header and the search belong to MainTabs (one for the three tabs, as Fossify Phone's
 * https://github.com/FossifyOrg/Phone activity_main.xml main_menu): this tab filters with its [query] and
 * draws under the header by [padding]. The All and Missed filters open the list (Google's Phone keeps
 * its Recents filter chips at the top of the list).
 */
@Composable
fun RecentsScreen(
    visible: Boolean, query: String, padding: PaddingValues, onOpenNumber: (String) -> Unit,
    // The call log as the store reads it, null until it is read; a screenshot test gives fixed calls here, the phone's
    // stores being empty on the JVM, as Contacts' ListScreen takes `all`.
    calls: List<com.yaz.dialer.core.calllog.CallEntry>? = koinInject<CallHistory>().let { h ->
        h.entries.collectAsState().value.takeIf { h.loaded.collectAsState().value }
    },
    contacts: List<com.yaz.dialer.core.dial.PhoneEntry> = koinInject<PhoneBook>().entries.collectAsState().value,
    // The selection and its bar, held by MainTabs, which draws the bar in the tabs' controls row (CallLogActionBar).
    actionMode: CallLogActionMode = rememberSaveable(saver = CallLogActionMode.Saver) { CallLogActionMode() },
    // The deletes waiting behind the Undo bar, held by MainTabs, which draws the bar over the tabs (TabFrame's overlay).
    undo: UndoDelete = rememberUndoDelete(koinInject()),
    // The tabs' search is open: the list shows at its start, as the model opens its search as a new list at its top.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    searchOpen: Boolean = false
) {
    val history: CallHistory = koinInject()
    val book: PhoneBook = koinInject()
    val haptics = rememberHaptics()
    var allowed by remember { mutableStateOf(history.canRead()) }
    // The accounts' labels and colours asked of Telecom once each, forgotten when the list pauses, as CallLogAdapter's
    // pauseCache resets its CallLogCache.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#pauseCache
    val context = LocalContext.current
    val callLogCache = remember(context) { CallLogCache(context) }
    // Read again on each return, as SMS's conversations read the role again: the call log allowed in Android's page
    // for the app shows at once.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
    LifecycleResumeEffect(Unit) {
        allowed = history.canRead()
        onPauseOrDispose { callLogCache.reset() }
    }
    // Asked while Android still asks; refused for good, the dialog says so and opens Android's page for the app, as
    // SMS's place and microphone (ui/component/PermissionHelp.kt).
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
    val ask = rememberPermissionAsk(
        arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG),
        title = "Call history is off",
        message = "Allow Call logs for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) { allowed = history.canRead() }
    LaunchedEffect(allowed) {
        if (allowed) {
            history.refresh()
            if (book.canRead()) book.refresh()
        }
    }
    val everyCall = calls.orEmpty()
    // A deleted call waits a few seconds for "Undo" before the log is touched: it is out of the list meanwhile ([undo]).
    val entries = remember(everyCall, undo.hidden) { if (undo.hidden.isEmpty()) everyCall else everyCall.filter { it.id !in undo.hidden } }
    val loaded = calls != null
    val index = remember(contacts, com.yaz.dialer.core.dial.PrivateNames.version.intValue) { PhoneIndex(contacts) }
    // The filter's pair, as FilterSpinnerHelper's onItemSelected hands it to onFilterChanged: the account chosen (null
    // for all accounts) and the call type (CALL_TYPE_ALL for all), both kept across a rotation.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#onItemSelected
    var selectedAccount by rememberSaveable { mutableStateOf<PhoneAccountHandle?>(null) }
    var selectedType by rememberSaveable { mutableStateOf(CallLogQueryHandler.CALL_TYPE_ALL) }
    val sections = remember(entries, selectedType, selectedAccount, query, index) {
        val q = People.plain(query.trim())
        val digits = query.filter(Char::isDigit)
        CallGrouping.sections(
            entries.filter { call ->
                CallLogQueryHandler.fetchCalls(call, selectedType, selectedAccount?.componentName?.flattenToString(), selectedAccount?.id) && (
                    q.isEmpty() ||
                        (digits.length >= 2 && call.key.contains(digits)) ||
                        People.plain(index.find(call.key)?.name ?: call.cachedName.orEmpty()).let { name ->
                            name.startsWith(q) || name.split(' ', '-').any { it.startsWith(q) }
                        }
                    )
            }
        )
    }
    // Several cards taken at once, as SMS's conversation list takes them (its `picked`, after AOSP Messaging's multi
    // select): null out of the selection, else the keys of the cards taken, each a group's newest call id as the list
    // keys its cards. What a selection deletes is LineageOS's CallLogAdapter rule (deleteSelectedItems, below).
    // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
    // not ported: handleMarkAsUnread (conversations only), handlePin (conversations only), handleUnpin (conversations only), canReport (spam: conversations only), notSpam (spam: conversations only), reportSpam (spam: conversations only), say (the conversations' spoken summary), encrypted (Dialer's card marks its own), membersOf (no group calls), nameOf (CallLine names its card), onActionBarArchive (no archive of calls), onActionBarBlock (blocking stays one number at a time, in the card's menu), onActionBarTrash (no Trash: the Undo bar), deleteForever (no Trash), moveToTrash (no Trash), confirmTrashMany (the Undo bar gives the way back, as LineageOS's confirmation dialog would: no dialog), holdConversation (CallLine's own PillMenu opens on a long press), cards (the list's items below), ConversationsScreen (only its selection is ported here)
    // not ported: openConversation (its selection branch is pickGroup below; opening is the card's onOpen)
    // not ported: peekConversation (its selection branch is pickGroup below; a glance has no place in Recents)
    // A card is a group of the shown list, so what the list no longer shows leaves the selection. The set is the action
    // mode's selectedItems (CallLogActionMode below), held above the tab so its bar stands in the tabs' controls row.
    var picked by actionMode::selectedItems
    val existing = remember(sections) { sections.flatMap { it.groups }.mapTo(HashSet()) { it.first.id } }
    // What the bar reads and does: the cards shown (Select all) and the delete of the cards taken, every call of each
    // group behind the Undo bar (deleteSelectedItems, core/calllog/CallLogSelection.kt).
    androidx.compose.runtime.SideEffect {
        actionMode.shownItems = existing
        actionMode.deleteSelectedItems = { taken -> deleteSelectedItems(taken, sections.flatMap { it.groups }) { undo.delete(it) } }
    }
    // Only while Recents is in front: Back on another tab or over the dialpad is theirs.
    androidx.activity.compose.BackHandler(picked != null && visible) { picked = null }
    // The list moves under a selection: what was taken and is gone leaves it, and an empty one ends it.
    LaunchedEffect(existing) {
        val taking = picked ?: return@LaunchedEffect
        val still = taking.filterTo(HashSet()) { it in existing }
        if (still.size != taking.size) picked = still.ifEmpty { null }
    }
    // A tap and a long press on a card: out of a selection, the number's page and the card's menu; with a selection
    // going, both take the card or give it back (SMS's openConversation and peekConversation).
    val pickGroup: (CallGroup) -> Unit = { group ->
        val taking = picked.orEmpty()
        val key = group.first.id
        picked = (if (key in taking) taking - key else taking + key).ifEmpty { null }
    }

    val settingsStore: com.yaz.dialer.data.settings.SettingsStore = koinInject()
    val settings by settingsStore.settings.collectAsState()
    // "Clear call history?" asked (the button at the list's end).
    var confirmClear by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The list's items come and go on the theme's motion scheme (its animateItem below).
    val motionScheme = MaterialTheme.motionScheme
    // The missed calls are read when the tab is left, never while it shows (MainTabs' setCurrentTab and onActivityStop,
    // navigation/DialerApp.kt, through markMissedCallsAsReadAndRemoveNotifications below): the dots stay in sight.

    // The scroll state goes up to MainTabs: the header's drag and the dock's drag scroll this list.
    val handUp = LocalTabScroll.current
    LaunchedEffect(listState) { handUp?.invoke(listState) }
    // NewSearchFragment's onCreateView: the search list starts at its top, at its opening and at each query.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    LaunchedEffect(searchOpen, query) { if (searchOpen) listState.scrollToItem(0) }

    // Several cards taken: their bar is CallLogActionBar (below), which MainTabs draws in the tabs' controls row, pinned
    // above the list while the selection lives.

      Box(Modifier.fillMaxSize()) {
        when {
            // Each empty state one line and its one action, on the kit's EmptyZone (an empty message draws nothing), as
            // Frontr's views say only their state (requests.md point 42; Suite U2).
            !allowed -> EmptyZone(
                title = "Call history not allowed",
                message = "",
                icon = AppIcons.Recents,
                actionLabel = "Allow",
                onAction = ask,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            !loaded -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingMark(size = 72.dp) }
            entries.isEmpty() -> EmptyZone(
                title = "No calls yet",
                message = "",
                icon = AppIcons.Recents,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
            else -> {
                    // As many columns as fit, each card at least 280 dp, as SMS's conversation list
                    // (ConversationsScreen.kt, after Android's "Feed" canonical layout, GridCells.Adaptive(minSize):
                    // https://developer.android.com/guide/topics/large-screens/large-screen-canonical-layouts):
                    // one column on a phone upright.
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        val gap = 8.dp
                        // The side dock (DialerApp draws it over the tabs' left margin when the readable column
                        // leaves room, ui/component/FloatingDock.kt SideDockClearance = 96 dp) is cleared on both
                        // sides so the grid stays centred under the search row; with less room DialerApp already
                        // pads the tab by that clearance. Insets as Material 3 navigation rail guidance puts it:
                        // content beside the rail, never under it
                        // (https://m3.material.io/components/navigation-rail/guidelines).
                        val rail = if (LocalReadableInset.current >= SideDockClearance) SideDockClearance else 0.dp
                        val inner = maxWidth - PageGutter * 2 - rail * 2
                        val columns = ((inner + gap) / (CARD_MIN_WIDTH + gap)).toInt().coerceIn(1, 4)
                        val cell = (inner - gap * (columns - 1)) / columns
                        val wide = if (columns == 1) Modifier.widthIn(max = LINE_WIDTH).fillMaxWidth() else Modifier.fillMaxWidth()
                        // The first row one list spacing under the header, as every row under the one above it.
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = PageGutter + rail, end = PageGutter + rail, top = padding.calculateTopPadding() + gap, bottom = padding.calculateBottomPadding()),
                            verticalArrangement = Arrangement.spacedBy(gap),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // The filters stay at the head of the list, centred, so a filter that leaves nothing
                            // can still be turned off.
                            // With a selection going, and until its bar has left the controls' row (the model hides
                            // what the action mode covers until onDestroyActionMode), the filters are still measured, so
                            // the list does not move, but not placed, so they are neither drawn, touched nor read
                            // (Compose's Modifier.layout, its sample measuring the element and placing it, here only
                            // once no action mode is shown).
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/layout/LayoutModifier.kt#layout
                            // not ported: layout (Compose's own, called as it is), LayoutModifier, LayoutModifierImpl and their intrinsics (layout's defaults kept)
                            item(key = "filters") {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(Modifier.layout { measurable, constraints ->
                                        val placeable = measurable.measure(constraints)
                                        layout(placeable.width, placeable.height) {
                                            if (picked == null && !actionMode.actionMode) placeable.placeRelative(0, 0)
                                        }
                                    }) {
                                        Filters(selectedAccount, selectedType, onFilterChanged = { account, callType ->
                                            // Another filter ends the selection, as SMS's filter menu does (onFilter).
                                            picked = null
                                            selectedAccount = account
                                            selectedType = callType
                                        })
                                    }
                                }
                            }
                            if (sections.isEmpty()) {
                                item(key = "none") {
                                    EmptyZone(
                                        title = if (query.isNotBlank()) "No calls found" else "No calls here",
                                        message = "",
                                        icon = selectedType?.let(::kindIcon) ?: AppIcons.Recents,
                                        modifier = Modifier.fillParentMaxHeight(0.7f)
                                    )
                                }
                            }
                            // A deleted group fades out and the cards under it slide up (back down on Undo), each keyed
                            // item by LazyItemScope.animateItem on the theme's MotionScheme.expressive() specs: the fades
                            // on defaultEffectsSpec, the moves on defaultSpatialSpec (Apache-2.0, The Android Open Source
                            // Project).
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                            // The day group headers, Today, Yesterday and Older, as LineageOS's CallLogAdapter shows one
                            // above a row whose day group is not the previous row's (DAY_GROUP_NONE before the first):
                            // each group's day group from the date of its first call and the time now, as
                            // CallLogGroupBuilder's addGroups reads System.currentTimeMillis.
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#L768-L780
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#getPreviousDayGroup
                            // not ported: getPreviousDayGroup, moveToPreviousNonHiddenRow (the previous section's group is kept in previousGroup; the rows waiting for Undo are already out of the list)
                            val currentTime = System.currentTimeMillis()
                            var previousGroup = DAY_GROUP_NONE
                            sections.forEach { section ->
                                val currentDayGroup = getDayGroup(section.groups.first().first.date, currentTime)
                                if (currentDayGroup != previousGroup) {
                                    item(key = "day/$currentDayGroup") {
                                        // The day group on the cards' gutter: it starts where their face starts.
                                        Text(
                                            getGroupDescription(currentDayGroup),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = motionScheme.defaultEffectsSpec(),
                                                placementSpec = motionScheme.defaultSpatialSpec(),
                                                fadeOutSpec = motionScheme.defaultEffectsSpec()
                                            ).then(wide).padding(start = CARD_CONTENT_START, top = 12.dp, bottom = 2.dp)
                                        )
                                    }
                                }
                                previousGroup = currentDayGroup
                                val line: @Composable (CallGroup, Modifier) -> Unit = { group, m ->
                                    CallLine(
                                        group, index, salesAllowed = settings.salesAllowed, callLogCache = callLogCache,
                                        onOpen = { if (picked == null) onOpenNumber(group.first.number) else pickGroup(group) },
                                        onDelete = { undo.delete(group.calls.map { it.id }) },
                                        selected = picked?.contains(group.first.id),
                                        onSelect = { picked = setOf(group.first.id) },
                                        onPick = { pickGroup(group) },
                                        // A tap on the face takes the card or gives it back, a selection going or not,
                                        // as Thunderbird's message list toggles a message from its avatar.
                                        // https://raw.githubusercontent.com/thunderbird/thunderbird-android/main/legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messagelist/MessageListAdapter.kt#onAvatarClick
                                        // not ported: MessageListAdapter (Recents' list is its own), onToggleMessageFlag (no star on a call), the swipes, createComposableMessageViewHolder's other listeners
                                        onAvatarClick = { pickGroup(group) },
                                        onNotSales = { number, allow -> settingsStore.update { it.copy(salesAllowed = com.yaz.dialer.core.call.ScreeningRules.withAllowed(it.salesAllowed, number, allow)) } },
                                        modifier = m,
                                        even = columns > 1
                                    )
                                }
                                // Each card, or each row of cards, its own animateItem on the theme's MotionScheme
                                // specs, as the day above it.
                                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
                                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                                // not ported: animateItem (Compose's own, called with the scheme's specs), expressive (the theme's MotionScheme.expressive(), Theme.kt)
                                if (columns == 1) {
                                    items(section.groups, key = { "call/${it.first.id}" }) { group ->
                                        line(group, Modifier.animateItem(
                                            fadeInSpec = motionScheme.defaultEffectsSpec(),
                                            placementSpec = motionScheme.defaultSpatialSpec(),
                                            fadeOutSpec = motionScheme.defaultEffectsSpec()
                                        ).then(wide))
                                    }
                                } else {
                                    items(section.groups.chunked(columns), key = { row -> "call/${row.first().first.id}" }) { row ->
                                        CardRow(
                                            row, cell, gap, id = { it.first.id },
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = motionScheme.defaultEffectsSpec(),
                                                placementSpec = motionScheme.defaultSpatialSpec(),
                                                fadeOutSpec = motionScheme.defaultEffectsSpec()
                                            ),
                                            card = line
                                        )
                                    }
                                }
                            }
                            // The whole history cleared from the list's end, after its last card: LineageOS's call log
                            // keeps it in its options menu (call_log_options.xml, delete_all, opening ClearCallLogDialog);
                            // Dialer has no menu there, so the list ends with it as the number page ends with "Delete
                            // this history": the same QuietButton, its icon and gap for the button's height as Material
                            // sizes them, 16 dp under the last card (the list's own spacing counted in), and the same
                            // animateItem on the theme's MotionScheme.expressive() specs, the fades on defaultEffectsSpec,
                            // the move on defaultSpatialSpec.
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/menu/call_log_options.xml#delete_all
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#iconSizeFor
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                            // not ported: iconSizeFor (Material's own, called for ButtonDefaults.MinHeight), animateItem (Compose's own, called with the scheme's specs), expressive (the theme's MotionScheme.expressive(), Theme.kt)
                            // Only under the whole history: under a filter or a search it would read as clearing what is shown.
                            // Nor with a selection going, as SMS's Trash hides its "Restore all" while one is taken.
                            if (sections.isNotEmpty() && selectedType == CallLogQueryHandler.CALL_TYPE_ALL && selectedAccount == null && query.isBlank() && picked == null) {
                                item(key = "clear") {
                                    Column(Modifier.animateItem(
                                        fadeInSpec = motionScheme.defaultEffectsSpec(),
                                        placementSpec = motionScheme.defaultSpatialSpec(),
                                        fadeOutSpec = motionScheme.defaultEffectsSpec()
                                    ).then(wide), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Spacer(Modifier.height(16.dp - gap))
                                        QuietButton(onClick = { confirmClear = true }) {
                                            Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)))
                                            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)))
                                            Text("Clear call history")
                                        }
                                    }
                                }
                            }
                        }
                    }
            }
        }
        // The Undo bar is drawn by MainTabs over the tabs (TabFrame's overlay), where the glass has the tabs to bend.
      }

    if (confirmClear) {
        // LineageOS's ClearCallLogDialog.onCreateDialog: its title, its one line, Cancel and the confirmation, cancelable;
        // the confirmation cancels the missed call notifications and runs ClearCallLogWorker off the main thread
        // (CallHistory.clearCallLog). A delete waiting behind the Undo bar is done first, so no Undo stays up over an
        // emptied list. Drawn by the kit's ZoneAlertDialog, Material's AlertDialog and its slots (onDismissRequest,
        // title, text, confirmButton, dismissButton), its window dropping touches while another app's window covers it
        // (refuseObscuredTaps, a dangerous confirmation).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/ClearCallLogDialog.java#onCreateDialog
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AlertDialog.kt#AlertDialog
        // not ported: onCreateDialog (as a function of its own: Compose draws the dialog here while confirmClear holds), ProgressDialog (the clear is quick and the list empties as the log's observer reads it again), setIconAttribute (the app's dialogs are a title and one line), AlertDialog (Material's own, drawn by ZoneAlertDialog)
        ZoneAlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear call history?") },
            text = { Text("Every call is deleted from this phone's history.") },
            confirmButton = {
                BoldButton(filled = true, onClick = {
                    confirmClear = false
                    undo.commit()
                    history.clearCallLog()
                }) { Text("Clear") }
            },
            dismissButton = { QuietButton(onClick = { confirmClear = false }) { Text("Cancel") } },
            refuseObscuredTaps = true
        )
    }
}

/**
 * Recents' action mode, held by MainTabs so its bar stands in the tabs' controls row over the list, as CallLogAdapter's
 * ActionMode stands in the action bar. selectedItems: the cards taken, each a group's newest call id, null while no
 * action mode lives; shownItems: the cards the list shows now; actionMode: the bar is drawn, coming in or leaving, so
 * what it hides comes back only once it is gone (showMultiSelectRemoveView); title: updateActionBar's count, kept while
 * the bar leaves. The selection is kept across a rotation (its Saver), as the adapter's saved instance state keeps it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#L136-L192
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#updateActionBar
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#onAllSelected
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#onAllDeselected
 * not ported: onPrepareActionMode (platform: Compose recomposes the bar), announceforAccessibility (platform:
 * announceForAccessibility deprecated since API 36), showDeleteSelectedItemsDialog (in
 * app/src/main/java/com/yaz/dialer/feature/recents/UndoDelete.kt#UndoBar), selectAllMode and deselectAllMode
 * (platform: Select all hides once all are taken), getVoicemailId (platform: no visual voicemail here)
 */
@Stable
class CallLogActionMode {
    var selectedItems by mutableStateOf<Set<Long>?>(null)
    var shownItems by mutableStateOf<Set<Long>>(emptySet())
    var actionMode by mutableStateOf(false)
    // Set by updateActionBar while the bar is composed, which reads selectedItems: no state of its own.
    var title = 0
    // CallLogAdapter's deleteSelectedItems for the cards taken, set by RecentsScreen (behind the Undo bar).
    var deleteSelectedItems: (Set<Long>) -> Unit = {}

    // Called when the action mode is created.
    fun onCreateActionMode() {
        actionMode = true
        updateActionBar()
    }

    // Called when the user selects the delete item.
    fun onActionItemClicked(): Boolean {
        val selected = selectedItems.orEmpty().filterTo(HashSet()) { it in shownItems }
        if (selected.size > 0) {
            deleteSelectedItems(selected)
            onAllDeselected()
        }
        return true
    }

    // Called when the action mode's bar is gone.
    fun onDestroyActionMode() {
        actionMode = false
    }

    fun updateActionBar() {
        val selected = selectedItems ?: return
        title = selected.count { it in shownItems }
    }

    fun onAllSelected() {
        selectedItems = HashSet(shownItems)
        updateActionBar()
    }

    fun onAllDeselected() {
        selectedItems = null
        updateActionBar()
    }

    fun isActionModeStateEnabled(): Boolean = selectedItems != null

    companion object {
        val Saver: Saver<CallLogActionMode, LongArray> = Saver(
            save = { it.selectedItems?.toLongArray() },
            restore = { listOfSelectedItems ->
                CallLogActionMode().apply { if (listOfSelectedItems.isNotEmpty()) selectedItems = listOfSelectedItems.toHashSet() }
            }
        )
    }
}

/**
 * The action mode's bar, drawn by MainTabs in the tabs' controls row while a selection lives, pinned above the list as
 * the model's ActionMode over its list: leave (the mode's close), the count "N selected" (updateActionBar's setTitle),
 * Select all (onAllSelected) and Delete (onActionItemClicked, then the mode finished). The count keeps the last one
 * while the bar leaves. Its pieces are the former selection pill's, Leave, the count, Select all and Delete in
 * FlorisBoard's ImeUi order, each button FloatingAction's face at the filters' resting elevation (FloatingPane's
 * Level0: flat, as the filters' pills), the count plain text, the row wrapping as the filters' FlowRow.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#updateActionBar
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#L257-L298
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingAction
 * not ported: AnimatedVisibility, slideInVertically, slideOutVertically, fadeIn and fadeOut (in
 * app/src/main/java/com/yaz/dialer/feature/main/TabFrame.kt#TabFrame), the pill's own FloatingPane and Row (platform:
 * a count is no tap target), FloatingAction's ElevationTokens.Level3 (platform: flat as the filters' pills)
 * not ported: updateActionBar (in app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLogActionMode)
 * not ported: FloatingAction (in app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingAction)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CallLogActionBar(actionMode: CallLogActionMode) {
    val haptics = rememberHaptics()
    // onCreateActionMode and onDestroyActionMode: the bar is the action mode while it is drawn, its leave included.
    DisposableEffect(actionMode) {
        actionMode.onCreateActionMode()
        onDispose { actionMode.onDestroyActionMode() }
    }
    val picked = actionMode.selectedItems
    actionMode.updateActionBar()
    val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
    val floatingAction: @Composable (ImageVector, String, Color, () -> Unit) -> Unit = { icon, label, tint, onClick ->
        FloatingPane(
            shape = CircleShape,
            onClick = onClick,
            modifier = Modifier.size(TopActionSize).semantics { contentDescription = label }
        ) {
            Box(Modifier.size(TopActionSize), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 6.dp)
    ) {
        val leave: @Composable () -> Unit = {
            floatingAction(AppIcons.Close, "Leave the selection", MaterialTheme.colorScheme.primary) {
                haptics.tick()
                actionMode.onAllDeselected()
            }
        }
        val count: @Composable () -> Unit = {
            Text("${actionMode.title} selected", style = MaterialTheme.typography.titleMedium)
        }
        val selectAll: @Composable () -> Unit = {
            // Select all: every card the list shows now.
            if (picked != null && actionMode.title < actionMode.shownItems.size) {
                floatingAction(AppIcons.CheckCircle, "Select all", MaterialTheme.colorScheme.primary) {
                    haptics.tick()
                    actionMode.onAllSelected()
                }
            }
        }
        val delete: @Composable () -> Unit = {
            floatingAction(AppIcons.Delete, "Delete", MaterialTheme.colorScheme.error) {
                haptics.done()
                actionMode.onActionItemClicked()
            }
        }
        val inOrder = listOf(leave, count, selectAll, delete)
        (if (oneHandedMode == OneHandedMode.START) inOrder.asReversed() else inOrder).forEach { it() }
    }
}

/**
 * Mark all missed calls as read if Keyguard not locked and possible (CallLogFragment's own words): CallHistory's
 * markMissedSeen is callLogQueryHandler's markMissedCallsAsRead with CallLogNotificationsService's cancelAllMissedCalls.
 * Called by MainTabs when the tab is left (setCurrentTab) and when the app leaves the front from it (onActivityStop).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogFragment.java#markMissedCallsAsReadAndRemoveNotifications
 */
fun markMissedCallsAsReadAndRemoveNotifications(context: Context, callLogQueryHandler: CallHistory?) {
    if (callLogQueryHandler != null
        && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
        callLogQueryHandler.markMissedSeen()
    }
}

/** A call type of the filter and its name, as FilterSpinnerHelper's TypeItem. */
private class TypeItem(val value: CallKind?, val label: String)

/** An account of the filter and its name, as FilterSpinnerHelper's AccountItem. */
private class AccountItem(val account: PhoneAccountHandle, val label: String)

/**
 * The call types Recents filters on, in the model's order: all, incoming, outgoing, missed, blocked, as
 * FilterSpinnerHelper's createTypeAdapter lists them, each named by the word the cards use for the kind.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#createTypeAdapter
 * not ported: the voicemail item (includeVoicemail: no visual voicemail here), the ArrayAdapter (the kit's menu draws
 * the items)
 */
private fun createTypeAdapter(): List<TypeItem> {
    val items = ArrayList<TypeItem>()
    items.add(TypeItem(CallLogQueryHandler.CALL_TYPE_ALL, "All"))
    items.add(TypeItem(CallKind.INCOMING, kindWord(CallKind.INCOMING)))
    items.add(TypeItem(CallKind.OUTGOING, kindWord(CallKind.OUTGOING)))
    items.add(TypeItem(CallKind.MISSED, kindWord(CallKind.MISSED)))
    items.add(TypeItem(CallKind.BLOCKED, kindWord(CallKind.BLOCKED)))
    return items
}

/**
 * The calling accounts Recents filters on, as FilterSpinnerHelper's createAccountAdapter: Telecom's call capable
 * accounts, read only with READ_PHONE_STATE (TelecomUtil checks it), each named by PhoneAccountUtils' label, an
 * account without a label skipped. PhoneAccountUtils names no account on a phone with one, so the list stays empty
 * there, as initSpinner hides a spinner of one item.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#createAccountAdapter
 * not ported: the "all accounts" item (the All pill clears the account), the ArrayAdapter (the kit's menu draws the
 * items)
 */
private fun createAccountAdapter(context: Context): List<AccountItem> {
    val items = ArrayList<AccountItem>()
    for (account in TelecomUtil.getCallCapablePhoneAccounts(context)) {
        val displayName = PhoneAccountUtils.getAccountLabel(context, account)
        if (!TextUtils.isEmpty(displayName)) {
            items.add(AccountItem(account, displayName!!))
        }
    }
    return items
}

/**
 * The filters at the head of the list, LineageOS Dialer's FilterSpinnerHelper drawn as pills: All and Missed, the types
 * the list is opened with most, as two pills; the other types and the accounts in the kit's PillMenu behind a third
 * pill, the kit's MenuPill, named by the choice it holds (the type first) and in the accent while one is set. A choice
 * picked again is cleared; All clears both, Missed keeps the account. Each change hands both to [onFilterChanged], as
 * onItemSelected gives the listener the account and the type. The pills wrap to a second line where three do not fit.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#onItemSelected
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassMenu.kt#MenuPill
 * not ported: onItemSelected (its steps are the pills' and the menu rows' onClick below), MenuPill (the kit's, called as
 * it is), the two Spinners, initSpinner's view lookup and listener (the pills and the menu instead), onNothingSelected
 * (a menu always picks or closes), OnFilterChangedListener (a lambda, the state hoisted in RecentsScreen), TAG
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Filters(
    selectedAccount: PhoneAccountHandle?,
    selectedType: CallKind?,
    onFilterChanged: (PhoneAccountHandle?, CallKind?) -> Unit
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val typeItems = remember { createTypeAdapter() }
    // Read again each time the menu opens or closes: a SIM added or READ_PHONE_STATE given shows at once.
    val accountItems = remember(context, expanded) { createAccountAdapter(context) }
    val pillItems = typeItems.filter { it.value == CallLogQueryHandler.CALL_TYPE_ALL || it.value == CallKind.MISSED }
    val menuItems = typeItems.filter { it !in pillItems }
    val menuType = menuItems.firstOrNull { it.value == selectedType }
    val menuAccount = accountItems.firstOrNull { it.account == selectedAccount }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        pillItems.forEach { item ->
            val all = item.value == CallLogQueryHandler.CALL_TYPE_ALL
            FloatingPane(
                shape = CircleShape,
                accent = if (all) selectedType == CallLogQueryHandler.CALL_TYPE_ALL && selectedAccount == null else selectedType == item.value,
                onClick = {
                    haptics.tick()
                    onFilterChanged(if (all) null else selectedAccount, item.value)
                }
            ) {
                Text(item.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp))
            }
        }
        // A tap opens Material's anchored menu, the kit's GlassMenu under the pill (the pill never moves; only a long
        // press lifts an item, CallLine below): the types of call one DropdownMenuGroup, the accounts a second, the
        // chosen ones selected (points 93, 168).
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopupContent
        // not ported: GlassMenu (the kit's copy in ui/component, called as it is)
        Box {
            MenuPill(
                icon = menuType?.value?.let(::kindIcon) ?: if (menuAccount != null) AppIcons.Smartphone else AppIcons.Recents,
                label = menuType?.label ?: menuAccount?.label ?: "More",
                expanded = expanded,
                onClick = { expanded = true },
                accent = menuType != null || selectedAccount != null,
                trailingIcon = AppIcons.ExpandMore
            )
            GlassMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                val count = listOf(menuItems, accountItems).count { it.isNotEmpty() }
                if (menuItems.isNotEmpty()) {
                    DropdownMenuGroup(index = 0, count = count) {
                        menuItems.forEach { item ->
                            SelectableDropdownMenuItem(
                                selected = selectedType == item.value,
                                onClick = {
                                    expanded = false
                                    onFilterChanged(selectedAccount, if (selectedType == item.value) CallLogQueryHandler.CALL_TYPE_ALL else item.value)
                                },
                                text = item.label
                            )
                        }
                    }
                }
                if (accountItems.isNotEmpty()) {
                    DropdownMenuGroup(index = count - 1, count = count) {
                        accountItems.forEach { item ->
                            SelectableDropdownMenuItem(
                                selected = selectedAccount == item.account,
                                onClick = {
                                    expanded = false
                                    onFilterChanged(if (selectedAccount == item.account) null else item.account, selectedType)
                                },
                                text = item.label
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CallLine(
    group: CallGroup, index: PhoneIndex, salesAllowed: Set<String>, callLogCache: CallLogCache,
    onOpen: () -> Unit, onDelete: () -> Unit, onNotSales: (String, Boolean) -> Unit,
    /** Several at once (SMS's ConversationLine `selected`): null out of a selection, else whether this one is taken. */
    selected: Boolean? = null,
    /** The menu's Select: a selection starts with this card. */
    onSelect: () -> Unit = {},
    /** With a selection going, a long press takes or gives back this card, as a tap does. */
    onPick: () -> Unit = {},
    /** A tap on the face: takes this card or gives it back, with or without a selection going. */
    onAvatarClick: () -> Unit = {},
    /** The card's outer size: a column's width, or a grid cell's. */
    modifier: Modifier = Modifier.widthIn(max = LINE_WIDTH).fillMaxWidth(),
    /** In a grid of several columns every card has the same least height; in one column each is as tall as it needs. */
    even: Boolean = false
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val dial: DialRequests = koinInject()
    val call = group.first
    // For a blocked call, why: "Blocked, sales call". A sales call can be allowed from here.
    val prefixes by koinInject<com.yaz.dialer.data.settings.PrefixStore>().rules.collectAsState()
    val why = remember(call.id, call.blockReason, prefixes) { blockedWhy(context, call, prefixes) }
    val isSales = why == "sales call"
    val allowedNow = isSales && com.yaz.dialer.core.call.ScreeningRules.isAllowed(salesAllowed, call.number)
    val contact = if (call.hidden) null else index.find(call.key)
    // An empty name (a log line or a contact saved with ""), as blank, falls back to the number.
    val name = (contact?.name ?: call.cachedName)?.takeIf { it.isNotBlank() }
    // AOSP's primary text: "Private" for a hidden number, the formatted number, else "Unknown"
    // (CallLogEntryText.java, https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllogutils/CallLogEntryText.java).
    val shown = if (call.hidden) "Private number" else Numbers.format(context, call.number).ifBlank { "Unknown" }
    val menu = rememberPillMenu()
    var confirmBlock by remember { mutableStateOf(false) }
    // The note's dialog, started with its arguments (CallSubjectDialog.start), shown while they are set, as the dialpad's.
    var callSubjectDialog by remember { mutableStateOf<android.os.Bundle?>(null) }

    fun callBack() {
        haptics.firm()
        // Without the call permission the number waits in the dialpad.
        if (!Dialing.call(context, call.number)) dial.open(call.number)
    }

    // No swipe on a row (Google's Phone: a row is tapped or held, the pager swipes between tabs); its actions
    // stay in the long press menu below.
    // In a grid row the card fills the cell's height (CardRow makes the row as tall as its tallest card) and its row
    // stays centred in it, as SMS's ConversationLine; in one column the height is the card's own.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationLine
    Box(modifier) {
    Box(Modifier.fillMaxSize().then(menu.tracker)) {
        // The list card of every app: Material 3's extraLarge corner (ShapeTokens.CornerExtraLarge, 28 dp,
        // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ShapeTokens.kt).
        val shape = MaterialTheme.shapes.extraLarge
        ZoneSurface(
            shape = shape,
            // With a selection going a tap and a long press both take the card or give it back, its menu never opens
            // (SMS's holdConversation and peekConversation); TalkBack says whether it is taken.
            // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
            // not ported: holdConversation (the menu is CallLine's PillMenu), peekConversation (no glance in Recents), the swipes SMS turns off while selecting (Recents' cards have none)
            modifier = Modifier.fillMaxSize().clip(shape)
                .semantics { if (selected != null) this.selected = selected }
                .combinedClickable(
                    onClickLabel = when (selected) { null -> "Details"; true -> "Unselect"; false -> "Select" },
                    onLongClickLabel = when (selected) { null -> "More"; true -> "Unselect"; false -> "Select" },
                    onClick = {
                        haptics.tick()
                        onOpen()
                    },
                    onLongClick = {
                        if (selected == null) menu.open()
                        else {
                            haptics.tick()
                            onPick()
                        }
                    }
                )
        ) {
            // The person card, as SMS's conversation card (ConversationsScreen.kt ConversationLine): a fixed column
            // for the face with its name under it on one line, the last call as a bubble beside it, the call button
            // at the end. Every card has the same least height so a grid row stays even.
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            // FlorisBoard's ImeUi row: the one-handed side read from the settings, the element put before the others
            // for START and after them for END. Here the call button is that element: at the card's end for a right
            // hand, at its start, before the face, for a left hand (Settings' Left-handed); the face, the name, the
            // time and the bubble keep their order, and the card's paddings trade sides with the button.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
            // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset, the IME modes
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = if (even) CARD_HEIGHT else 0.dp).padding(
                    start = if (oneHandedMode == OneHandedMode.START) 10.dp else CARD_CONTENT_START,
                    end = if (oneHandedMode == OneHandedMode.START) CARD_CONTENT_START else 10.dp,
                    top = 10.dp,
                    bottom = 10.dp
                )
            ) {
                // The card's call button, shared with Helplines' cards (CallCards.kt).
                @Composable
                fun CallButton() = CallButton(selected, call.hidden, ::callBack)
                if (oneHandedMode == OneHandedMode.START) {
                    CallButton()
                    Spacer(Modifier.width(6.dp))
                }
                // AOSP Dialer's call log entry (new_call_log_entry.xml,
                // https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllog/ui/res/layout/new_call_log_entry.xml):
                // the photo, then the name on the first line and the call's type and time on the second, the call
                // button at the end, so the words take the card's whole width (the user, 2026-10-28: room wasted
                // beside a short "Missed", a long reason cramped under the face).
                // The face at the list's one size, Material's list item leading avatar (ContactsScreen.kt).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ListTokens.kt#ItemLeadingAvatarSize
                // The face is its own target (onAvatarClick, Thunderbird's avatar toggling the selection), at its own size
                // and place: Compose's clickable extends its touch bounds to the minimum touch target by itself
                // (developer.android.com/develop/ui/compose/accessibility/api-defaults, "Minimum touch target sizes"),
                // taking no room; the tick as the other toggles; TalkBack says Select and the name, or Selected. No clip
                // (it would cut the face's lock mark and redraw its edge): the press is Material's unbounded ripple, a
                // circle from the face's centre at the face's radius.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Ripple.kt#ripple
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clickable(
                            interactionSource = null,
                            indication = androidx.compose.material3.ripple(bounded = false, radius = ItemLeadingAvatarSize / 2),
                            role = Role.Button,
                            onClickLabel = if (selected == true) "Unselect" else "Select"
                        ) {
                            haptics.tick()
                            onAvatarClick()
                        }
                        .semantics {
                            contentDescription = if (selected == true) "Selected" else "Select ${name ?: shown}"
                        }
                ) {
                Box {
                    // Taken in the selection: the check stands where the face was, in the accent, as SMS's
                    // ConversationLine draws it. Dialer's check comes in its own disc (Material's check_circle, 20 of
                    // its 24 units): drawn so its disc is the face's size.
                    if (selected == true) Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(ItemLeadingAvatarSize)
                    ) {
                        Icon(
                            AppIcons.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.requiredSize(ItemLeadingAvatarSize * 24 / 20)
                        )
                    }
                    else ContactAvatar(name, contact?.photo, ItemLeadingAvatarSize, look = contact?.look)
                    if (call.encrypted) CallFaceMark(AppIcons.Lock, "End-to-end encrypted", Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp))
                }
                }
                // Bold if not read: a missed call not seen yet, as the model's call log row sets it (Apache-2.0, The
                // Android Open Source Project): the name and the call's date in the bold typeface, the date in the
                // primary text colour, the default typeface and the secondary colour once read. Its other steps are
                // the card's own pieces: the call type icons, the count, the date and the account label are
                // LastCallBubble's and the time's below, the name's text is name ?: shown.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/PhoneCallDetailsHelper.java#setPhoneCallDetails
                // not ported: callTypeIcons, setShowVideo, setShowHd, setShowWifi, setShowAssistedDialed, setShowRtt (LastCallBubble's CallTypeIconsView)
                // not ported: setDetailText, callCount, callAccountLabel (LastCallBubble), setNameView (WholeText's name ?: shown)
                val isRead = !group.unseen
                val typeface = if (isRead) FontWeight.Normal else FontWeight.Bold
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    // First line: the name, then the time at its end (iOS Phone's recents put the time on the name's
                    // line). The name wraps whole on the lines it needs, never cut nor ellipsised, the card growing in
                    // height: the kit's WholeText, as Frontr's folder rows let their name wrap.
                    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
                    // The time is never cut and never wraps: Frontr's post page puts its actions so (point 59), a
                    // FlowRow whose end item takes the rest of its line and, when the line is full, drops under the
                    // start item, still at the end. So the time ends the name's line while both fit, else it stands
                    // under the name; either way at the card's end, the times of every card in one column, and no
                    // word of the name is broken to make room (200 %, a 360 dp phone). First baselines aligned.
                    // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/post/PostDetailScreen.kt#PostBody
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WholeText(
                            name ?: shown,
                            // The name starts at the face's side whatever its script: an Arabic name in a
                            // left-to-right app would otherwise end up against the time (Compose's TextDirection,
                            // https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/style/TextDirection.kt).
                            style = MaterialTheme.typography.titleMedium.copy(
                                textDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr,
                                fontWeight = typeface
                            ),
                            color = if (call.kind == CallKind.MISSED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            // CardRow asks the card's intrinsic height, where a FlowRow counts an item's least width:
                            // the name's longest word, so the time seemed to fit beside a name that wraps, and the card
                            // came out one line short. The name's least width is its one line width (IntrinsicSize.Max),
                            // the width the layout gives it, up to the whole line: height and layout agree.
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/Intrinsic.kt#IntrinsicSize
                            // not ported: IntrinsicSize, requiredWidth, requiredHeight (Compose's own, width(IntrinsicSize) called as it is)
                            modifier = Modifier.width(IntrinsicSize.Max).alignByBaseline()
                        )
                        // The weighted end item, as Frontr's actions row. A FlowRow places a weighted item by its least
                        // width, so the time reports its one line width as its least (IntrinsicSize.Max) and is never
                        // squeezed (androidx FlowLayout.kt: weighted items are measured by their intrinsic widths).
                        // https://github.com/androidx/androidx/blob/androidx-main/compose/foundation/foundation-layout/src/commonMain/kotlin/androidx/compose/foundation/layout/FlowLayout.kt#measureAndCache
                        Row(Modifier.weight(1f).alignByBaseline(), horizontalArrangement = Arrangement.End) {
                            Text(
                                timeLabel(context, call.date),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = typeface,
                                color = if (isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(IntrinsicSize.Max)
                            )
                        }
                    }
                    LastCallBubble(group, why, allowedNow, callLogCache, Modifier.fillMaxWidth())
                }
                // The kit's mark of what is new, inside the row before the call button: the dot in the accent while the
                // missed call is not seen, its slot opening and closing as NewDot's AnimatedVisibility makes it.
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/NewDot.kt#NewDot
                // not ported: NewDot (the kit's own, called as it is with its visible and modifier)
                NewDot(visible = !isRead, modifier = Modifier.padding(start = 6.dp))
                if (oneHandedMode == OneHandedMode.END) {
                    Spacer(Modifier.width(6.dp))
                    CallButton()
                }
            }
            }
        }
        val answerTint = customColors().answer.accent
        // The row's video call button, asked of Telecom only when the menu opens: the group's video icon
        // (getCallTypeIcons of getCallFeatures, as LastCallBubble shows it), its account, its voicemail type.
        val videoCallButtonVisible = remember(menu.shown, call.id, group.calls) {
            menu.shown && isVideoCallButtonVisible(
                context,
                call.number,
                call.hidden,
                isVideoShown = getCallTypeIcons(getCallFeatures(group.calls)).showVideo,
                accountHandle = TelecomUtil.composePhoneAccountHandle(call.accountComponentName, call.accountId),
                callLogCache = callLogCache,
                isVoicemail = call.kind == CallKind.VOICEMAIL
            )
        }
        // The row's Call with a note, asked of Telecom only when the menu opens: bindActionButtons' rule, the newest
        // call's account supports a call subject, the number is not the voicemail's and can be called.
        val callWithNoteButtonVisible = remember(menu.shown, call.id) {
            menu.shown && isCallWithNoteButtonVisible(
                call.number,
                call.hidden,
                TelecomUtil.composePhoneAccountHandle(call.accountComponentName, call.accountId),
                callLogCache
            )
        }
        // A row whose intent no app answers is not listed, as PersonActions hides its tiles (point 127): asked when the
        // menu opens, through NumberActions' intents and isIntentRegistered.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions
        // not ported: PersonActions' tiles, their flow and sizes (in app/src/main/java/com/yaz/dialer/ui/component/PersonActions.kt#PersonActions)
        val canMessage = remember(menu.shown, call.id) {
            menu.shown && !call.hidden && NumberActions.isIntentRegistered(context, NumberActions.messageIntent(call.number))
        }
        val canContact = remember(menu.shown, call.id, contact?.contactId) {
            menu.shown && !call.hidden && NumberActions.isIntentRegistered(
                context,
                if (contact == null) NumberActions.addIntent(call.number) else NumberActions.openIntent(contact.contactId)
            )
        }
        PillMenu(
            menu,
            buildList {
                if (isSales) {
                    // A number in a sales range that is not one: it rings from now on (saved in Settings, not in Android's blocked list).
                    // Settings' icon for the same list of allowed numbers (point 127).
                    add(
                        PillItem(AppIcons.CheckCircle, if (allowedNow) "Sales call again" else "Not a sales call", PillMotion.BOUNCE) {
                            haptics.firm()
                            onNotSales(call.number, !allowedNow)
                        }
                    )
                }
                if (!call.hidden) {
                    add(PillItem(AppIcons.Call, "Call", PillMotion.BOUNCE, answerTint) { callBack() })
                    // The video call button of the model's row, after its call button: bindActionButtons' rule
                    // (isVideoCallButtonVisible) asked when the menu opens, its onClick the video call intent
                    // (placeVideoCall); without the call permission the number waits in the dialpad, as callBack.
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#bindActionButtons
                    // not ported: bindActionButtons (isVideoCallButtonVisible's steps), its other buttons (this menu's own items)
                    if (videoCallButtonVisible) {
                        add(PillItem(AppIcons.Videocam, "Video call", PillMotion.BOUNCE) {
                            haptics.firm()
                            if (!placeVideoCall(context, call.number)) dial.open(call.number)
                        })
                    }
                    // Call with a note, after the call buttons as the model's row lays it: its onClick starts the
                    // note's dialog with the photo, the contact, the name or number on top, the number and the call's
                    // account (CallSubjectDialog.start's arguments).
                    if (callWithNoteButtonVisible) {
                        add(PillItem(CallNote, "Call with a note", PillMotion.BOUNCE) {
                            callSubjectDialog = CallSubjectDialog.start(
                                -1L,
                                contact?.photo?.let(Uri::parse),
                                contact?.contactId?.takeIf { it > 0 }?.let { ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, it) },
                                name ?: shown /* top line of contact view in call subject dialog */,
                                call.number,
                                if (TextUtils.isEmpty(name)) null else shown, /* second line of contact view in dialog. */
                                null, /* phone number type (e.g. mobile) in second line of contact view */
                                CallSubjectDialog.TYPE_DEFAULT,
                                TelecomUtil.composePhoneAccountHandle(call.accountComponentName, call.accountId)
                            )
                        })
                    }
                    if (canMessage) {
                        add(PillItem(AppIcons.Message, "Send a message", PillMotion.WIGGLE) { NumberActions.message(context, call.number) })
                    }
                    add(PillItem(AppIcons.Copy, "Copy number", PillMotion.BOUNCE) { NumberActions.copy(context, call.number) })
                    // Edit number before call, right after Copy as the model's context menu adds it, for a number that
                    // can be dialled (canEditBeforeCall, below): onMenuItemClick's ACTION_DIAL with the number becomes
                    // our own dialpad opened on it through DialRequests, the cursor at its end (the dialpad's field
                    // starts with its selection there).
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#onMenuItemClick
                    // not ported: onMenuItemClick (the kit's menu: each PillItem holds its own action)
                    if (canEditBeforeCall(call.number, call.hidden)) {
                        add(PillItem(AppIcons.Dialpad, "Edit before call", PillMotion.BOUNCE) { dial.open(call.number) })
                    }
                    if (!canContact) {
                        // No contacts app takes the number: neither item.
                    } else if (contact == null) {
                        add(PillItem(AppIcons.PersonAdd, "Add to contacts", PillMotion.BOUNCE) { NumberActions.addContact(context, call.number) })
                    } else if (contact.contactId > 0) {
                        // A saved person opens in Contacts (one job each), Favorites' item as it is; a private person
                        // (PrivateNames.CONTACT_ID, -2) gets neither item.
                        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/favorites/FavoritesScreen.kt#FavoriteTile
                        // not ported: FavoriteTile's tile and its Call, Send a message, Calls items (Recents has its own)
                        // not ported: NumberActions.openContact (in app/src/main/java/com/yaz/dialer/core/dial/NumberActions.kt#NumberActions)
                        add(PillItem(AppIcons.Person, "Open in Contacts", PillMotion.BOUNCE) { NumberActions.openContact(context, contact.contactId) })
                    }
                }
                // Select, before the red group, as SMS's conversation menu offers it (its onRoomSelectClick, picked =
                // setOf(c.threadId)): a selection starts with this card.
                // https://raw.githubusercontent.com/213YaZ786/SMS/main/app/src/main/java/com/yaz/sms/feature/conversations/ConversationsScreen.kt#ConversationsScreen
                // not ported: the rest of SMS's menu (conversations' own: read, pin, archive, report)
                add(PillItem(AppIcons.CheckCircle, "Select", PillMotion.BOUNCE) { onSelect() })
                if (!call.hidden && NumberActions.canBlock(context)) {
                    add(PillItem(AppIcons.Block, "Block", PillMotion.WIGGLE, danger = true) { confirmBlock = true })
                }
                add(PillItem(AppIcons.Delete, "Delete from history", PillMotion.DROP, danger = true) { onDelete() })
            }
        )
    }
    }

    if (confirmBlock) {
        BlockConfirm(name ?: shown, onDismiss = { confirmBlock = false }) {
            confirmBlock = false
            NumberActions.block(context, call.number)
        }
    }

    // The note's dialog, the dialpad's CallSubjectDialog as it is. Its Send & call places the call with the dialog's
    // account and subject (CallIntentBuilder, as the dialpad's); without the call permission the number waits in the
    // dialpad, as callBack.
    callSubjectDialog?.let { arguments ->
        CallSubjectDialog(
            arguments = arguments,
            finish = { callSubjectDialog = null },
            placeCall = { number, phoneAccountHandle, subject ->
                haptics.firm()
                val extras = CallIntentBuilder().setPhoneAccountHandle(phoneAccountHandle).setCallSubject(subject).build()
                if (!Dialing.call(context, number, extras)) dial.open(number)
            }
        )
    }
}

/**
 * Whether a call log row offers Call with a note: LineageOS's bindActionButtons shows callWithNoteButtonView when the
 * row's account supports a call subject (CallLogCache's doesAccountSupportCallSubject), the number is not the voicemail's
 * (isVoicemailNumber) and there is a contact info for it (info != null: here, a number that can be called, as the
 * row's other call buttons ask canPlaceCallToNumber).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#bindActionButtons
 * not ported: bindActionButtons' other buttons (callButtonView, videoCallButtonView: isVideoCallButtonVisible;
 * createNewContactButtonView, addToExistingContactButtonView, sendMessageView, detailsButtonView, blockReportView,
 * blockView, unblockView, reportNotSpamView: this menu's own items), voicemailPlaybackView, sendVoicemailButtonView,
 * isFullyUndialableVoicemail, isEmergencyNumber (Recents keeps no voicemail line of its own; an emergency number can
 * not be called with a subject by Telecom), setActionContentDescriptions, updateBlockReportActions (the kit's
 * PillItem labels), canSupportAssistedDialing (assisted dialing: none here)
 */
internal fun isCallWithNoteButtonVisible(
    number: String,
    hidden: Boolean,
    accountHandle: android.telecom.PhoneAccountHandle?,
    callLogCache: CallLogCache
): Boolean {
    val canPlaceCallToNumber = canPlaceCallsTo(number, hidden)
    if (!canPlaceCallToNumber) {
        return false
    }
    val isVoicemailNumber = callLogCache.isVoicemailNumber(accountHandle, number)
    val supportsCallSubject = callLogCache.doesAccountSupportCallSubject(accountHandle)
    return supportsCallSubject && !isVoicemailNumber
}

/**
 * The model's Call with a note icon (Material Symbols' call note, 960 grid), drawn as the app's icons are.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/resources/res/drawable/ic_call_note_white_24dp.xml
 */
internal val CallNote: ImageVector by lazy {
    ImageVector.Builder(
        name = "CallNote",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(
                "M480,520L480,160Q480,143 491.5,131.5Q503,120 520,120L800,120Q817,120 828.5,131.5Q840,143 840,160L840,360Q840,377 828.5,388.5Q817,400 800,400L600,400L480,520ZM560,320L760,320L760,200L560,200L560,320ZM560,320L560,200L560,200L560,320L560,320ZM798,840Q673,840 551,785.5Q429,731 329,631Q229,531 174.5,409Q120,287 120,162Q120,144 132,132Q144,120 162,120L324,120Q338,120 349,129.5Q360,139 362,152L388,292Q390,308 387,319Q384,330 376,338L279,436Q299,473 326.5,507.5Q354,542 387,574Q418,605 452,631.5Q486,658 524,680L618,586Q627,577 641.5,572.5Q656,568 670,570L808,598Q822,602 831,612.5Q840,623 840,636L840,798Q840,816 828,828Q816,840 798,840ZM241,360L307,294Q307,294 307,294Q307,294 307,294L290,200Q290,200 290,200Q290,200 290,200L201,200Q201,200 201,200Q201,200 201,200Q206,241 215,281Q224,321 241,360ZM599,718Q638,735 678.5,745Q719,755 760,758Q760,758 760,758Q760,758 760,758L760,670Q760,670 760,670Q760,670 760,670L666,651Q666,651 666,651Q666,651 666,651L599,718ZM241,360Q241,360 241,360Q241,360 241,360Q241,360 241,360Q241,360 241,360L241,360Q241,360 241,360Q241,360 241,360L241,360Q241,360 241,360Q241,360 241,360L241,360ZM599,718L599,718Q599,718 599,718Q599,718 599,718L599,718Q599,718 599,718Q599,718 599,718L599,718Q599,718 599,718Q599,718 599,718Q599,718 599,718Q599,718 599,718Z"
            ).toNodes(),
            fill = SolidColor(Color.Black)
        )
    }.build()
}

/**
 * Determines the description for a day group: LineageOS Dialer's CallLogAdapter (Apache-2.0, The Android Open Source
 * Project), its call_log_header_today, _yesterday and _other, read through Compose's stringResource.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#getGroupDescription
 *
 * @param group The day group to retrieve the description for.
 * @return The day group description.
 */
@Composable
private fun getGroupDescription(group: Int): String {
    return if (group == DAY_GROUP_TODAY) {
        stringResource(R.string.call_log_header_today)
    } else if (group == DAY_GROUP_YESTERDAY) {
        stringResource(R.string.call_log_header_yesterday)
    } else {
        stringResource(R.string.call_log_header_other)
    }
}

private val LINE_WIDTH = 640.dp

/** Where a card's content starts inside it: its face, and the days over the cards. */
private val CARD_CONTENT_START = 12.dp

/**
 * Whether a number can be put in the dialpad to be changed before the call, Recents' long press and the number page
 * alike. LineageOS's onCreateContextMenu: "The edit number before call does not show up if any of the conditions
 * apply: 1) Number cannot be called 2) Number is the voicemail number 3) Number is a SIP address". [hidden] is the call
 * log's presentation not allowed or its number empty (CallHistory's CallEntry.hidden), canPlaceCallsTo's first two tests.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#L966-L1031
 * not ported: onCreateContextMenu (the kit's PillMenu lists the items, CallLine above), isVoicemailNumber (CallLogCache
 * asks TelecomManager.isVoiceMailNumber with the call's phone account, which CallEntry does not keep)
 */
internal fun canEditBeforeCall(number: String, hidden: Boolean): Boolean =
    canPlaceCallsTo(number, hidden) && !isSipNumber(number)

/**
 * PhoneNumberHelper's test of a number that can be called, its presentation and emptiness read as [hidden].
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#canPlaceCallsTo
 */
internal fun canPlaceCallsTo(number: CharSequence, hidden: Boolean): Boolean =
    !hidden && number.isNotEmpty() && !isLegacyUnknownNumbers(number)

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isSipNumber */
private fun isSipNumber(number: CharSequence?): Boolean = number != null && isUriNumber(number.toString())

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isLegacyUnknownNumbers */
private fun isLegacyUnknownNumbers(number: CharSequence?): Boolean =
    number != null && LEGACY_UNKNOWN_NUMBERS.contains(number.toString())

private val LEGACY_UNKNOWN_NUMBERS: Set<String> = hashSetOf("-1", "-2", "-3")

/**
 * Note we allow either "@" or "%40" to indicate a URI, in case the passed-in string is URI-escaped. (Neither "@" nor
 * "%40" will ever be found in a legal PSTN number.)
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isUriNumber
 */
private fun isUriNumber(number: String?): Boolean = number != null && (number.contains("@") || number.contains("%40"))
