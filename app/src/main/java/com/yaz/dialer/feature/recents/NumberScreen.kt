package com.yaz.dialer.feature.recents

import com.yaz.dialer.ui.component.FloatingAction
import com.yaz.dialer.ui.component.FloatingFrame
import com.yaz.dialer.ui.component.FloatingTop
import com.yaz.dialer.ui.component.PageGutter
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ShapeDefaults
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.PrefixRules
import com.yaz.dialer.core.call.nameIsNumber
import androidx.compose.ui.graphics.graphicsLayer
import com.yaz.dialer.core.call.ScreeningRules
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.feature.settings.PrefixDialog
import com.yaz.dialer.feature.settings.rememberPrefixRegion
import com.yaz.dialer.core.calllog.CallGrouping
import com.yaz.dialer.core.calllog.Rhythms
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.core.dial.NumberActions
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.calllog.CallHistory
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
    // The call log and the phone's contacts as the stores read them; a screenshot test gives fixed ones here, the
    // phone's stores being empty on the JVM, as Contacts' ContactScreen takes `shown`.
    everyCall: List<com.yaz.dialer.core.calllog.CallEntry> = koinInject<CallHistory>().entries.collectAsState().value,
    contacts: List<com.yaz.dialer.core.dial.PhoneEntry> = koinInject<PhoneBook>().entries.collectAsState().value
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val history: CallHistory = koinInject()
    val dial: DialRequests = koinInject()
    LaunchedEffect(Unit) { history.refresh() }
    // One call deleted waits a few seconds for "Undo" before the log is touched (UndoDelete).
    val undo = rememberUndoDelete(history)
    val entries = remember(everyCall, undo.hidden) { if (undo.hidden.isEmpty()) everyCall else everyCall.filter { it.id !in undo.hidden } }
    val key = remember(number) { T9.clean(number) }
    val hidden = key.isEmpty()
    val calls = remember(entries, key) {
        entries.filter { if (hidden) it.hidden else !it.hidden && CallGrouping.sameDigits(it.key, key) }
    }
    val contact = remember(contacts, com.yaz.dialer.core.dial.PrivateNames.version.intValue, key) { if (hidden) null else PhoneIndex(contacts).find(key) }
    val shown = if (hidden) "Private number" else Numbers.format(context, number)

    var blocked by remember(number) { mutableStateOf(!hidden && NumberActions.isBlocked(context, number)) }
    var confirmBlock by remember { mutableStateOf(false) }
    // The user's blocked prefixes (Settings lists them): this page can add one, starting from this number.
    val prefixStore: PrefixStore = koinInject()
    val prefixes by prefixStore.rules.collectAsState()
    val prefixRegion = rememberPrefixRegion()
    var askPrefix by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val pageScroll = rememberScrollState()
    FloatingFrame(
        bottom = 0.dp,
        scroll = pageScroll,
        // No back arrow: the system back leaves (Frontr's pages, the user 2026-12-02; ui-rules 25). The empty top keeps
        // the page clear of the status bar.
        // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/search/SearchScreen.kt#SearchScreen
        top = { FloatingTop(null) },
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
        Box(Modifier.fillMaxWidth().graphicsLayer { translationY = -pageScroll.value.toFloat() }) {
            HeroGlow(contact?.photo, height = padding.calculateTopPadding() + 180.dp, color = color?.let { androidx.compose.ui.graphics.Color(it) })
        }
        Column(Modifier.fillMaxSize().verticalScroll(pageScroll),horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = padding.calculateTopPadding()).widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = PageGutter)
            ) {
                Spacer(Modifier.height(8.dp))
                val settingsStore: com.yaz.dialer.data.settings.SettingsStore = koinInject()
                val settings by settingsStore.settings.collectAsState()
                val allowed = !hidden && ScreeningRules.isAllowed(settings.salesAllowed, number)
                val salesBadge = !hidden && (allowed || calls.any { blockedWhy(context, it, prefixes) == "sales call" })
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
                    // "Blocked" does nothing when touched, so it has no zone; "Not a sales call" is a capsule
                    // (PersonBadge), shown for a number the sales call block turned away: one touch says it is not one (and back).
                    badges = if (blocked || salesBadge) {
                        {
                            if (blocked) Text("Blocked", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                            if (salesBadge) PersonBadge(
                                AppIcons.CheckCircle,
                                "Not a sales call",
                                modifier = Modifier.semantics { stateDescription = if (allowed) "On" else "Off" },
                                accent = allowed
                            ) {
                                settingsStore.update { it.copy(salesAllowed = ScreeningRules.withAllowed(it.salesAllowed, number, !allowed)) }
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
                            onCall = {
                                haptics.firm()
                                if (!Dialing.call(context, number)) {
                                    dial.open(number)
                                    onBack()
                                }
                            },
                            // Blocking is Dialer's own tile, appended to the shared flow.
                            extra = if (NumberActions.canBlock(context)) {
                                listOf(
                                    PersonActionSpec(AppIcons.Block, if (blocked) "Unblock" else "Block", tint = MaterialTheme.colorScheme.error) {
                                        if (blocked) {
                                            NumberActions.unblock(context, number)
                                            blocked = NumberActions.isBlocked(context, number)
                                        } else {
                                            confirmBlock = true
                                        }
                                    }
                                )
                            } else emptyList()
                        )
                        // A whole range of spam numbers (not an official sales range): the start of this number,
                        // only for a fixed, internet or service line (PrefixRules.offersRange), never a mobile.
                        if (PrefixRules.offersRange(number, prefixRegion)) QuietButton(onClick = { askPrefix = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Icon(AppIcons.Block, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Block numbers starting like this")
                        }
                    }
                }

                if (calls.size > 1) {
                    Spacer(Modifier.height(16.dp))
                    val rhythm = remember(calls) { Rhythms.of(calls, System.currentTimeMillis()) }
                    Box(Modifier.fillMaxWidth()) {
                        RhythmCard(rhythm) { hour ->
                            timeLabel(context, java.time.LocalDate.now().atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                        }
                    }
                }

                if (calls.isNotEmpty()) {
                    Spacer(Modifier.height(28.dp))
                    Text(
                        "History",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp)
                    )
                    // A card on the page: Material 3's extra large corner (ShapeDefaults,
                    // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
                    ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            calls.forEachIndexed { i, call ->
                                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                HistoryRow(call, blockedWhy(context, call, prefixes)) { undo.delete(listOf(call.id)) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    QuietButton(onClick = { confirmDelete = true }) {
                        Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Delete this history")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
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
            title = { Text("Delete these calls?") },
            text = { Text("The ${calls.size} calls with ${contact?.name ?: shown} leave the call history.") },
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
 * One call of a number's history. Swiped left or held, it can be deleted (the bar then offers Undo).
 * Source: Recents' CallLine in RecentsScreen.kt (SwipeRow end action, PillMenu with its tracker); the long
 * press through detectTapGestures and a long-click semantic, as Compose's tap-and-press docs show
 * (https://developer.android.com/develop/ui/compose/touch-input/pointer-input/tap-and-press).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryRow(call: com.yaz.dialer.core.calllog.CallEntry, why: String?, onDelete: () -> Unit) {
    val context = LocalContext.current
    val menu = rememberPillMenu()
    com.yaz.dialer.ui.component.SwipeRow(
        start = null,
        end = com.yaz.dialer.ui.component.SwipeAction(AppIcons.Delete, "Delete", danger = true) { onDelete() },
        modifier = Modifier.fillMaxWidth().clipToBounds()
    ) {
        Box(Modifier.fillMaxWidth().then(menu.tracker)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .semantics { onLongClick("More") { menu.open(); true } }
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { menu.open() }) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                KindBadge(call.kind, size = 32.dp)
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
            PillMenu(menu, listOf(PillItem(AppIcons.Delete, "Delete from history", PillMotion.DROP, danger = true) { onDelete() }))
        }
    }
}
