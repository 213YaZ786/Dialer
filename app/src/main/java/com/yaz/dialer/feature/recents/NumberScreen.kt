package com.yaz.dialer.feature.recents

import com.yaz.dialer.ui.component.FloatingAction
import com.yaz.dialer.ui.component.FloatingFrame
import com.yaz.dialer.ui.component.PageGutter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.PillItem
import com.yaz.dialer.ui.component.PillMenu
import com.yaz.dialer.ui.component.PillMotion
import com.yaz.dialer.ui.component.rememberPillMenu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.ShapeDefaults
import androidx.compose.ui.graphics.Shape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.yaz.dialer.ui.component.BoldButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import com.yaz.dialer.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.KeysActions
import com.yaz.dialer.core.call.PrefixRules
import com.yaz.dialer.core.call.nameIsNumber
import androidx.compose.ui.graphics.graphicsLayer
import com.yaz.dialer.core.call.ScreeningRules
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.feature.settings.PrefixDialog
import com.yaz.dialer.feature.settings.rememberPrefixRegion
import com.yaz.dialer.core.calllog.CallGrouping
import com.yaz.dialer.core.calllog.Rhythms
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.data.calllog.TelecomUtil
import com.yaz.dialer.core.call.isVideoCallButtonVisible
import com.yaz.dialer.core.call.placeVideoCall
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.BlockConfirm
import com.yaz.dialer.ui.component.HeroGlow
import com.yaz.dialer.ui.component.PersonActionSpec
import com.yaz.dialer.ui.component.PersonActions
import com.yaz.dialer.ui.component.PersonBadge
import com.yaz.dialer.ui.component.PersonHeader
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.WholeText
import com.yaz.dialer.ui.component.ZoneAlertDialog
import androidx.compose.ui.text.style.TextAlign
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.icon.AppIcons
import java.time.Instant
import java.time.ZoneId
import org.koin.compose.koinInject

/**
 * One number: who it is, what can be done with it, and every call with it,
 * newest first. Reached from a line of Recents.
 */
@Composable
fun NumberScreen(
    number: String, onBack: () -> Unit,
    // The number put in the dialpad, which comes up in front of this page (Edit before call, Call without the call
    // permission): the navigation's to do, so a page another app opened never leaves the dialpad behind it.
    onDial: (String) -> Unit,
    // The call log and the phone's contacts as the stores read them; a screenshot test gives fixed ones here, the
    // phone's stores being empty on the JVM, as Contacts' ContactScreen takes `shown`.
    everyCall: List<com.yaz.dialer.core.calllog.CallEntry> = koinInject<CallHistory>().entries.collectAsState().value,
    contacts: List<com.yaz.dialer.core.dial.PhoneEntry> = koinInject<PhoneBook>().entries.collectAsState().value,
    // Whether our SMS is there to show the chat's keys (KeysActions); a screenshot test sets it, the JVM having no SMS.
    canShowKeys: Boolean = LocalContext.current.let { remember(it) { KeysActions.canShowKeys(it) } }
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val history: CallHistory = koinInject()
    LaunchedEffect(Unit) { history.refresh() }
    // One call deleted waits a few seconds for "Undo" before the log is touched (UndoDelete).
    val undo = rememberUndoDelete(history)
    val entries = remember(everyCall, undo.hidden) { if (undo.hidden.isEmpty()) everyCall else everyCall.filter { it.id !in undo.hidden } }
    val key = remember(number) { T9.clean(number) }
    val hidden = key.isEmpty()
    val contact = remember(contacts, com.yaz.dialer.core.dial.PrivateNames.version.intValue, key) { if (hidden) null else PhoneIndex(contacts).find(key) }
    // A saved contact of several numbers is shown whole, as the model's onContactSelected opens the contact's own card
    // with every number on it (QuickContact.showQuickContact): the person read from the phone book by the contact's id,
    // their numbers as NumberChooser lists them. A private contact (its id -2) or a number of one contact stays as it is.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#onContactSelected
    // not ported: showQuickContact (platform: this page lists every number's calls)
    val contactId = contact?.contactId
    val person = remember(contacts, contactId) {
        contactId?.takeIf { it > 0 }?.let { id -> People.of(contacts.filter { it.contactId == id }).firstOrNull() }
            ?.takeIf { it.numbers.distinctBy { channel -> channel.number }.size > 1 }
    }
    // The page's calls: with this number, or with any of the person's numbers.
    val keys = remember(person, key) { person?.numbers?.map { T9.clean(it.number) }?.filter { it.isNotEmpty() }?.distinct() ?: listOf(key) }
    val calls = remember(entries, keys, hidden) {
        entries.filter { if (hidden) it.hidden else !it.hidden && keys.any { k -> CallGrouping.sameDigits(it.key, k) } }
    }
    val shown = if (hidden) "Private number" else Numbers.format(context, number)

    // Recents' video call rule for this number's calls: any of them a video call (getCallFeatures), the newest's account.
    val callLogCache = remember { CallLogCache(context) }
    val videoCallButtonVisible = remember(number, calls) {
        val newest = calls.firstOrNull()
        isVideoCallButtonVisible(
            context,
            number,
            hidden,
            isVideoShown = getCallTypeIcons(getCallFeatures(calls)).showVideo,
            accountHandle = newest?.let { TelecomUtil.composePhoneAccountHandle(it.accountComponentName, it.accountId) },
            callLogCache = callLogCache,
            isVoicemail = newest?.kind == com.yaz.dialer.core.calllog.CallKind.VOICEMAIL
        )
    }

    var blocked by remember(number) { mutableStateOf(!hidden && NumberActions.isBlocked(context, number)) }
    var confirmBlock by remember { mutableStateOf(false) }
    // The user's blocked prefixes (Settings lists them): this page can add one, starting from this number.
    val prefixStore: PrefixStore = koinInject()
    val prefixes by prefixStore.rules.collectAsState()
    val prefixRegion = rememberPrefixRegion()
    var askPrefix by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The rhythm's growth is played once per opening of this page, the flag held here and saved, never by its list item
    // (RhythmCard's played).
    var rhythmPlayed by androidx.compose.runtime.saveable.rememberSaveable(number) { mutableStateOf(false) }

    // The Undo's generation: one more each time a call leaves UndoDelete's hidden set (Undo tapped, or the log read
    // again), never when one goes into it. The history's rows are keyed by it (Compose's key), so a call brought back
    // is a new showing of its row, its swipe at rest, even while the list still fades the row that left; a row thrown
    // out keeps its state until it has gone.
    val undoGeneration = remember { intArrayOf(0) }
    val lastHidden = remember { arrayOf(undo.hidden) }
    if (!undo.hidden.containsAll(lastHidden[0])) undoGeneration[0]++
    lastHidden[0] = undo.hidden
    val generation = undoGeneration[0]

    // With several numbers, Call asks which one first, as a contact's row of the Contacts tab calls (PersonLine's
    // call: NumberChooser, then the call), the account chosen in Call via given to it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#PersonLine
    // not ported: PersonLine's row, its menu and video channel (in app/src/main/java/com/yaz/dialer/feature/contacts/ContactsScreen.kt#PersonLine)
    var choosing by remember { mutableStateOf(false) }
    var selectedAccountHandle by remember { mutableStateOf<android.telecom.PhoneAccountHandle?>(null) }
    fun placeVoiceCall(phoneNumber: String) {
        haptics.firm()
        val extras = com.yaz.dialer.feature.dialpad.CallIntentBuilder().setPhoneAccountHandle(selectedAccountHandle).build()
        selectedAccountHandle = null
        // Without the call permission the number waits in the dialpad, in front.
        if (!Dialing.call(context, phoneNumber, extras)) onDial(phoneNumber)
    }
    fun call() {
        if (person != null) {
            haptics.tick()
            choosing = true
            return
        }
        placeVoiceCall(number)
    }
    if (choosing && person != null) {
        com.yaz.dialer.feature.contacts.NumberChooser(person, onDismiss = {
            choosing = false
            selectedAccountHandle = null
        }) { picked ->
            choosing = false
            placeVoiceCall(picked)
        }
    }

    // The model's call button, held, chooses the account, then calls (onLongClick: AccountSelectionActivity with the
    // accounts that call tel: numbers, only when there are two or more and a number). Its way in here is a tile, Call
    // via, shown only then; the accounts are the dialpad's Call via rows (OptionsPopupMenu.show, CallViaRows) in the
    // kit's GlassMenu, under the page's tiles; the account chosen, the call is placed with it as CallIntentBuilder
    // sets it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calldetails/CallDetailsHeaderViewHolder.java#onLongClick
    // not ported: AccountSelectionActivity.createIntent (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#OptionsPopupMenu), DialerUtils.startActivityWithErrorToast (platform: the choice opens on this page)
    var callViaExpanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val popupMenu = remember { com.yaz.dialer.feature.dialpad.buildOptionsMenu() }
    val callWithItem = remember(number, hidden) {
        popupMenu.show(context, isDigitsEmpty = hidden || number.isEmpty(), selectedAccount = null)
        popupMenu.menu.first { it.itemId == com.yaz.dialer.feature.dialpad.CALL_WITH }
    }
    val canCallVia = callWithItem.isVisible && callWithItem.isEnabled
    fun onLongClick(): Boolean {
        if (canCallVia) {
            popupMenu.show(context, isDigitsEmpty = hidden || number.isEmpty(), selectedAccount = null)
            callViaExpanded = true
            return true
        }
        return false
    }
    fun onPhoneAccountSelected(item: com.yaz.dialer.feature.dialpad.OptionsMenuItem): Boolean {
        val intent = item.intent ?: return false
        selectedAccountHandle = androidx.core.content.IntentCompat.getParcelableExtra(
            intent, android.telecom.TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, android.telecom.PhoneAccountHandle::class.java
        )
        call()
        return true
    }

    // The page is a lazy list so the rhythm and each call of the history come and go by animateItem (below).
    val pageList = rememberLazyListState()
    FloatingFrame(
        bottom = 0.dp,
        scroll = pageList,
        // No back arrow: the system back leaves (Frontr's pages, the user 2026-12-02; ui-rules 25). The frame lays the
        // status bar's spacer itself, then this empty slot, so the header is the status bar alone: no band without a
        // title or an action (point 185).
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#FloatingFrame
        top = {},
        overlay = { UndoBar(undo, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp) }
    ) { padding ->
        // The person's colour, chosen in the Contacts app, when there is no photo.
        val color by androidx.compose.runtime.produceState<Int?>(null, contact?.contactId) {
            value = contact?.contactId?.let { id -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.yaz.dialer.core.dial.ContactLook.of(context, id)?.color } }
        }
        // The person's light behind the page, a sibling of the scrolling column as in Contacts' ContactScreen and SMS's PersonPage
        // (Box { HeroGlow; Column(verticalScroll) }): the bounce moves the content of the scroller only (androidx foundation
        // AndroidOverscroll.kt, StretchOverscrollNode), so the light stays still and no bare band shows above it. It leaves with
        // the scroll, read from the scroll state in the draw phase, never from the overscroll.
        Box(Modifier.fillMaxSize()) {
        // The light leaves with the page's first item, as far as it has scrolled; once that item has gone, the light,
        // shorter than it, is gone too.
        Box(Modifier.fillMaxWidth().graphicsLayer {
            if (pageList.firstVisibleItemIndex == 0) translationY = -pageList.firstVisibleItemScrollOffset.toFloat() else alpha = 0f
        }) {
            HeroGlow(contact?.photo, height = padding.calculateTopPadding() + 180.dp, color = color?.let { androidx.compose.ui.graphics.Color(it) })
        }
        // The page's readable column, centred, the gutter on both sides; its items come and go on the theme's motion.
        val column = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = PageGutter)
        val motionScheme = MaterialTheme.motionScheme
        LazyColumn(state = pageList, modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item(key = "person") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = padding.calculateTopPadding()).then(column)
            ) {
                Spacer(Modifier.height(8.dp))
                val settingsStore: com.yaz.dialer.data.settings.SettingsStore = koinInject()
                val settings by settingsStore.settings.collectAsState()
                val allowed = !hidden && ScreeningRules.isAllowed(settings.salesAllowed, number)
                val salesBadge = !hidden && (allowed || calls.any { blockedWhy(context, it, prefixes) == "sales call" })
                val keysBadge = !hidden && canShowKeys && calls.any { it.encrypted }
                // The shared person header (ui/component/PersonHeader), from AOSP Dialer's call details:
                // https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calldetails/res/layout/contact_container.xml
                // (QuickContactBadge opens the contact, then contact_name, phone_number, network toEndOf the photo; Apache-2.0).
                PersonHeader(
                    name = contact?.name?.takeUnless { nameIsNumber(it) } ?: shown,
                    // The number under the name only when the name is not the number (LineageOS Dialer, TopRow.shouldShowNumber:
                    // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java).
                    number = if (contact != null && !nameIsNumber(contact.name)) shown else null,
                    face = { size -> ContactAvatar(contact?.name?.takeUnless { nameIsNumber(it) }, contact?.photo, size, look = contact?.look) },
                    onFace = contact?.contactId?.takeIf { it > 0 }?.let { id -> { NumberActions.openContact(context, id) } },
                    // Where the number is from and the time there, from the number itself.
                    extra = if (hidden) null else {
                        { com.yaz.dialer.ui.component.PlaceLine(number, known = contact != null, modifier = Modifier.padding(top = 4.dp)) }
                    },
                    // The model's header holds the name, the number and the network only, no state line: the block
                    // state is the action's name (the Unblock tile, in red), so blocking never moves the header.
                    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/calldetails/res/layout/contact_container.xml
                    // "Not a sales call" is a capsule (PersonBadge), shown for a number the sales call block turned away:
                    // one touch says it is not one (and back).
                    // "Encrypted" beside it (SMS's person page has the same capsule) for a number called over the chat's
                    // encrypted line, when our SMS is there: one touch shows the chat's keys there (KeysActions.showKeys),
                    // as NumberActions.showCalls opens Dialer's page from the other apps. Both stand in the header's slot.
                    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/NumberScreen.kt#NumberScreen
                    badges = if (salesBadge || keysBadge) {
                        {
                            if (salesBadge) PersonBadge(
                                AppIcons.CheckCircle,
                                "Not a sales call",
                                modifier = Modifier.semantics { stateDescription = if (allowed) "On" else "Off" },
                                accent = allowed
                            ) {
                                settingsStore.update { it.copy(salesAllowed = ScreeningRules.withAllowed(it.salesAllowed, number, !allowed)) }
                            }
                            if (keysBadge) PersonBadge(AppIcons.Lock, "Encrypted") {
                                KeysActions.showKeys(context, number)
                            }
                        }
                    } else null
                )

                if (!hidden) {
                    Spacer(Modifier.height(28.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PersonActions(
                            number = if (hidden) null else number,
                            contactId = contact?.contactId,
                            onCall = { call() },
                            // Dialer's own tiles, appended to the shared flow. First Edit before call, right after Copy as
                            // the model's call details footer sets its edit beside copy (hidden with it for an empty
                            // number, its setPhoneNumber; here also for a number that cannot be dialled, as Recents'
                            // long press, canEditBeforeCall): its onClick's ACTION_DIAL with the number becomes our own
                            // dialpad opened on it, in front, the cursor at its end ([onDial]).
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calldetails/CallDetailsFooterViewHolder.java#onClick
                            // not ported: onClick (as one listener for every footer view: each tile holds its own action)
                            // Then blocking.
                            extra = buildList {
                                // First a video call, under Recents' rule (isVideoCallButtonVisible): the dialpad's
                                // placeCall with the video state, through placeVideoCall; without the call permission
                                // the number waits in the dialpad, in front, as onCall.
                                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#placeCall
                                // not ported: placeCall (placeVideoCall's), its position and onClose (the search's)
                                if (videoCallButtonVisible) {
                                    add(PersonActionSpec(AppIcons.Videocam, "Video call") {
                                        haptics.firm()
                                        if (!placeVideoCall(context, number)) onDial(number)
                                    })
                                }
                                // Call via, after the video call: the account chosen, then the call (onLongClick above).
                                if (canCallVia) {
                                    add(PersonActionSpec(AppIcons.Smartphone, "Call via") { onLongClick() })
                                }
                                if (canEditBeforeCall(number, hidden)) {
                                    add(PersonActionSpec(AppIcons.Dialpad, "Edit before call") { onDial(number) })
                                }
                                if (NumberActions.canBlock(context)) {
                                    add(PersonActionSpec(AppIcons.Block, if (blocked) "Unblock" else "Block", tint = MaterialTheme.colorScheme.error) {
                                        if (blocked) {
                                            NumberActions.unblock(context, number)
                                            blocked = NumberActions.isBlocked(context, number)
                                        } else {
                                            confirmBlock = true
                                        }
                                    })
                                }
                            }
                        )
                        // A whole range of spam numbers (not an official sales range): the start of this number,
                        // only for a fixed, internet or service line (PrefixRules.offersRange), never a mobile.
                        // The icon and its gap as Material sizes them for the button's height (a QuietButton is a text
                        // button of ButtonDefaults.MinHeight).
                        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#iconSizeFor
                        if (PrefixRules.offersRange(number, prefixRegion)) QuietButton(onClick = { askPrefix = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Icon(AppIcons.Block, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)))
                            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)))
                            Text("Block numbers starting like this")
                        }
                        // Call via's accounts in the kit's GlassMenu anchored on the tiles' column, a tap on a row calling
                        // with that account (point 168).
                        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopupContent
                        // not ported: GlassMenu (the kit's copy in ui/component, called as it is)
                        GlassMenu(expanded = callViaExpanded, onDismissRequest = { callViaExpanded = false }) {
                            DropdownMenuGroup(index = 0, count = 1) {
                                com.yaz.dialer.feature.dialpad.CallViaRows(callWithItem, ::onPhoneAccountSelected) { callViaExpanded = false }
                            }
                        }
                    }
                }

            }
            }

            // The rhythm, the history's title, each call and the delete button come and go by LazyItemScope.animateItem
            // on the theme's MotionScheme.expressive() specs, the fades on defaultEffectsSpec, the moves on
            // defaultSpatialSpec: deleting the second last call fades the rhythm out while the history slides up, a
            // deleted call fades while the calls under it slide up (Apache-2.0, The Android Open Source Project).
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/lazy/LazyItemScope.kt#animateItem
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
            // not ported: animateItem (Compose's own, called with the scheme's specs), expressive (the theme's MotionScheme.expressive(), Theme.kt)
            if (calls.size > 1) item(key = "rhythm") {
                Column(Modifier.animateItem(
                    fadeInSpec = motionScheme.defaultEffectsSpec(),
                    placementSpec = motionScheme.defaultSpatialSpec(),
                    fadeOutSpec = motionScheme.defaultEffectsSpec()
                ).then(column)) {
                    Spacer(Modifier.height(16.dp))
                    val rhythm = remember(calls) { Rhythms.of(calls, System.currentTimeMillis()) }
                    Box(Modifier.fillMaxWidth()) {
                        RhythmCard(rhythm, played = rhythmPlayed, onPlayed = { rhythmPlayed = true }) { hour ->
                            timeLabel(context, today().atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                        }
                    }
                }
            }

            if (calls.isNotEmpty()) {
                item(key = "history") {
                    Column(Modifier.animateItem(
                        fadeInSpec = motionScheme.defaultEffectsSpec(),
                        placementSpec = motionScheme.defaultSpatialSpec(),
                        fadeOutSpec = motionScheme.defaultEffectsSpec()
                    ).then(column)) {
                        Spacer(Modifier.height(28.dp))
                        // The title on the card's gutter: it starts where each call's row starts.
                        Text(
                            "History",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(start = ItemLeadingSpace, bottom = 8.dp)
                        )
                    }
                }
                // One card on the page, Material 3's extra large corner, cut into one item per call by segmentedShapes
                // (below this screen), its rows set apart by their own padding, never a line (software rules: space).
                itemsIndexed(calls, key = { _, call -> "call/${call.id}" }) { i, call ->
                    Box(Modifier.animateItem(
                        fadeInSpec = motionScheme.defaultEffectsSpec(),
                        placementSpec = motionScheme.defaultSpatialSpec(),
                        fadeOutSpec = motionScheme.defaultEffectsSpec()
                    ).then(column)) {
                        ZoneSurface(shape = segmentedShapes(i, calls.size), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(top = if (i == 0) 6.dp else 0.dp, bottom = if (i == calls.lastIndex) 6.dp else 0.dp)) {
                                // A new showing of the row after each Undo (generation, above); with several numbers, the
                                // call names its number.
                                androidx.compose.runtime.key(generation) {
                                    HistoryRow(
                                        call, blockedWhy(context, call, prefixes), onDial = onDial,
                                        numberShown = if (person != null) Numbers.format(context, call.number) else null
                                    ) { undo.delete(listOf(call.id)) }
                                }
                            }
                        }
                    }
                }
                item(key = "delete") {
                    Column(Modifier.animateItem(
                        fadeInSpec = motionScheme.defaultEffectsSpec(),
                        placementSpec = motionScheme.defaultSpatialSpec(),
                        fadeOutSpec = motionScheme.defaultEffectsSpec()
                    ).then(column), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(16.dp))
                        // The icon and its gap for the button's height, as Material sizes them.
                        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#iconSizeFor
                        QuietButton(onClick = { confirmDelete = true }) {
                            Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)))
                            Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)))
                            Text("Delete this history")
                        }
                    }
                }
            }
            item(key = "end") {
                Column {
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                }
            }
        }
        }
    }

    if (confirmBlock) {
        BlockConfirm(contact?.name ?: shown, onDismiss = { confirmBlock = false }) {
            confirmBlock = false
            NumberActions.block(context, number)
            blocked = NumberActions.isBlocked(context, number)
        }
    }
    if (askPrefix) {
        // The number as the user reads it (national at home), its first digits to be shortened.
        val digits = remember(number) { T9.clean(Numbers.format(context, number)) }
        PrefixDialog(
            initial = digits.take(if (digits.startsWith("+")) 7 else 6),
            region = prefixRegion,
            onDismiss = { askPrefix = false },
            onSave = {
                askPrefix = false
                prefixStore.update { rules -> PrefixRules.with(rules, it) }
            }
        )
    }
    if (confirmDelete) {
        ZoneAlertDialog(
            onDismissRequest = { confirmDelete = false },
            // A title alone, its count in the plural's own form (point 126).
            title = { Text(pluralStringResource(R.plurals.delete_calls_confirmation_dialog_title, calls.size, calls.size)) },
            confirmButton = {
                BoldButton(filled = true, onClick = {
                    confirmDelete = false
                    history.delete(calls.map { it.id })
                    onBack()
                }) { Text("Delete") }
            },
            dismissButton = { QuietButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/**
 * A call's row starts this far inside the history's card, and the History title over it: Material 3's list item
 * leading space, ListTokens.ItemLeadingSpace (MeasurementTokens.Space200, 16 dp; the tokens are internal to material3,
 * so its value here).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ListTokens.kt#ItemLeadingSpace
 */
private val ItemLeadingSpace = 16.0.dp

/**
 * The shape of the call at [index] of [count] in the history's one card, as Material 3's
 * ListItemDefaults.segmentedShapes gives a segmented list's items theirs: a single item takes all four corners of the
 * override shape, the first its top corners, the last its bottom corners, those between the default shape. Here the
 * override shape is the card's ShapeDefaults.ExtraLarge and the default shape that same shape with no corners, with no
 * gap between the items (Material's SegmentedGap and small inner corners would split the card the page keeps whole).
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ListItemDefaults.kt#segmentedShapes
 * not ported: remember (a plain function here, its shapes made at once), ListItemShapes (one shape is drawn, no states)
 */
private fun segmentedShapes(index: Int, count: Int): Shape {
    val overrideShape: CornerBasedShape = ShapeDefaults.ExtraLarge
    val defaultBaseShape: CornerBasedShape = overrideShape.copy(all = ZeroCornerSize)
    return when {
        count == 1 -> overrideShape
        index == 0 -> defaultBaseShape.copy(topStart = overrideShape.topStart, topEnd = overrideShape.topEnd)
        index == count - 1 -> defaultBaseShape.copy(bottomStart = overrideShape.bottomStart, bottomEnd = overrideShape.bottomEnd)
        else -> defaultBaseShape
    }
}

/**
 * One call of a number's history. Swiped left or held, it can be deleted (the bar then offers Undo).
 * Source: Recents' CallLine in RecentsScreen.kt (SwipeRow end action, PillMenu with its tracker); the long
 * press through detectTapGestures and a long-click semantic, as Compose's tap-and-press docs show
 * (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/tap-and-press).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryRow(
    call: com.yaz.dialer.core.calllog.CallEntry,
    why: String?,
    onDial: (String) -> Unit,
    numberShown: String? = null,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val menu = rememberPillMenu()
    com.yaz.dialer.ui.component.SwipeRow(
        start = null,
        // The delete confirms its value: the row settles out at the side it was thrown to and stays there while the
        // Undo bar hides it; Undo brings the call back as a new row at rest (Material's SwipeToDismissBox settle).
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SwipeToDismissBox.kt#SwipeToDismissBox
        // not ported: SwipeToDismissBox (in app/src/main/java/com/yaz/dialer/ui/component/SwipeRow.kt#SwipeRow)
        end = com.yaz.dialer.ui.component.SwipeAction(AppIcons.Delete, "Delete", danger = true, confirmValueChange = { true }) { onDelete() },
        modifier = Modifier.fillMaxWidth().clipToBounds()
    ) {
        Box(Modifier.fillMaxWidth().then(menu.tracker)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    // The row's words merged with its action, as Compose's clickable merges its children, so the focus
                    // lands on a row that says the call.
                    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/Clickable.kt#applySemantics
                    .semantics(mergeDescendants = true) { onLongClick("More") { menu.open(); true } }
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { menu.open() }) }
                    .padding(horizontal = ItemLeadingSpace, vertical = 12.dp)
            ) {
                // An encrypted call carries its lock on the kind's glyph, as a Recents card puts it on its face: the
                // glyph in a Box, CallFaceMark at its bottom end, 2 dp out.
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/recents/RecentsScreen.kt#CallLine
                // not ported: CallLine's name, bold if unread, call button and menu (the history row keeps its own)
                // not ported: CallFaceMark (called as it is)
                Box {
                    KindBadge(call.kind, size = 32.dp)
                    if (call.encrypted) CallFaceMark(AppIcons.Lock, "End-to-end encrypted", Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = 2.dp))
                }
                // The kind and the date each wrap whole on the lines they need (the kit's WholeText, as Frontr's
                // folder rows let their name wrap), never cut inside a word.
                // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/accounts/FoldersScreen.kt#FoldersScreen
                // The date is Frontr's end item (its post page's actions, point 59): a FlowRow whose weighted end item
                // takes the rest of the line and, when the line is full (200 %), drops under the kind, still at the
                // end. The dates end the rows, one column under another.
                // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/post/PostDetailScreen.kt#PostBody
                val day = Instant.ofEpochMilli(call.date).atZone(ZoneId.systemDefault()).toLocalDate()
                FlowRow(
                    Modifier.weight(1f).padding(start = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        WholeText(
                            kindLabel(call.kind) + (why?.let { ", $it" }.orEmpty()),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        if (call.duration > 0) {
                            WholeText(durationLabel(call.duration), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        // The number of the call, on a page of a person with several numbers.
                        if (numberShown != null) {
                            WholeText(numberShown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                        WholeText(
                            "${dayLabel(day)}, ${timeLabel(context, call.date)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
            // The model's actions on a call (its call details footer, Apache-2.0, The Android Open Source Project), in
            // its order: copy the number, edit it before the call, delete last, in red. setPhoneNumber hides copy and
            // edit for an empty number (here a hidden one, and edit too for a number that cannot be dialled,
            // canEditBeforeCall); onClick's copyText is NumberActions.copy, its ACTION_DIAL our own dialpad opened on
            // the number ([onDial]), its delete the row's undoable delete.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calldetails/CallDetailsFooterViewHolder.java#onClick
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calldetails/CallDetailsFooterViewHolder.java#setPhoneNumber
            // not ported: reportCallerId, ReportCallIdListener (Google's caller id service)
            // not ported: DeleteCallDetailsListener (onDelete is its delete)
            val number = if (call.hidden) "" else call.number
            PillMenu(
                menu,
                buildList {
                    if (number.isNotEmpty()) {
                        add(PillItem(AppIcons.Copy, "Copy number", PillMotion.BOUNCE) { NumberActions.copy(context, number) })
                        if (canEditBeforeCall(number, call.hidden)) {
                            add(PillItem(AppIcons.Dialpad, "Edit number before call", PillMotion.BOUNCE) { onDial(number) })
                        }
                    }
                    add(PillItem(AppIcons.Delete, "Delete", PillMotion.DROP, danger = true) { onDelete() })
                }
            )
        }
    }
}
