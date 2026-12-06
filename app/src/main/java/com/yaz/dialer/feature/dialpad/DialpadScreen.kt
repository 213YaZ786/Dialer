package com.yaz.dialer.feature.dialpad

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.provider.CallLog
import android.telephony.CarrierConfigManager
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import android.view.textclassifier.TextClassifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.forEachChangeReversed
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.KeyTones
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.ui.component.NetworkChip
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.ReadableMinSize
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.core.dial.T9Match
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.feature.call.GlassCallButton
import com.yaz.dialer.ui.component.TopActionSize
import com.yaz.dialer.ui.component.softTopEdge
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.GlassKeypad
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.keypadKeySide
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassZone
import com.yaz.dialer.ui.icon.AppIcons
import org.koin.compose.koinInject

/**
 * Typing a number: the twelve glass keys, the number as it will be dialled,
 * and above them the contacts it matches (by the letters on the keys, or
 * inside their numbers), a tap on one calls it. On a wide window the
 * contacts stand to the left of the keys.
 */
@Composable
fun DialpadScreen(
    initial: String, onClose: () -> Unit,
    // The phone's contacts and call log as the stores read them; a screenshot test gives fixed ones here, the phone's
    // stores being empty on the JVM, as Contacts' ListScreen takes `all`.
    entries: List<PhoneEntry> = koinInject<PhoneBook>().entries.collectAsState().value,
    calls: List<com.yaz.dialer.core.calllog.CallEntry> = koinInject<CallHistory>().entries.collectAsState().value
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val book: PhoneBook = koinInject()
    // The digits as LineageOS Dialer's DigitsEditText holds them (Apache-2.0): a text the keys write into at its
    // cursor, read by the screen as the number. The number the dialpad opens with goes in as fillDigitsIfNecessary
    // puts a dial intent's number: its Unicode digits and keypad letters made digits.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#fillDigitsIfNecessary
    fun fillDigitsIfNecessary(data: String): String =
        PhoneNumberUtils.convertKeypadLettersToDigits(PhoneNumberUtils.replaceUnicodeDigits(data))
    val digits = rememberSaveable(initial, saver = TextFieldState.Saver) { TextFieldState(fillDigitsIfNecessary(initial)) }
    val number by remember(digits) { derivedStateOf { digits.text.toString() } }
    // The country the app reads numbers in (the network's, else the language's): the digits grouped as it writes
    // them, and a pasted text searched for a number of it.
    val iso = remember { Numbers.countryIso(context) }
    val keyListener = remember(iso) { UnicodeDialerKeyListener(iso) }
    // The cursor shows at a tap on the digits and hides at their end (onClick, keyPressed and afterTextChanged below).
    var cursorVisible by remember { mutableStateOf(false) }

    val tones = remember { KeyTones(context) }
    DisposableEffect(Unit) { onDispose { tones.release() } }

    var contactsAllowed by remember { mutableStateOf(book.canRead()) }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsAllowed = granted
        if (granted) book.refresh()
    }
    LaunchedEffect(contactsAllowed) { if (contactsAllowed) book.refresh() }
    // Numbers called or calling lately that are not saved: found too, as
    // "Recent call", the number from yesterday's delivery is two digits away.
    val history: CallHistory = koinInject()
    LaunchedEffect(Unit) { history.refresh() }
    // Redial (LastNumberDialed below): the last number called, queried each time the dialpad shows as the model's
    // onResume does, freed when it leaves as its onPause does.
    val redial = remember(history) {
        LastNumberDialed(
            hasCallLogReadPermissions = history::canRead,
            getLastOutgoingCall = { CallLog.Calls.getLastOutgoingCall(context) }
        )
    }
    val redialScope = androidx.compose.runtime.rememberCoroutineScope()
    LifecycleResumeEffect(redial) {
        // Query the last dialed number. Do it first because hitting the DB is 'slow'. This call is asynchronous.
        val query = redialScope.launch { redial.queryLastOutgoingCall() }
        onPauseOrDispose {
            query.cancel()
            redial.clear()
        }
    }

    // The hint, LineageOS Dialer's updateDialpadHint (Apache-2.0, The Android Open Source Project): with no digits,
    // "Emergency calling not available" as the hint and as the digits' content description while
    // shouldShowEmergencyCallWarning, else the app's own hint and no description. Its digitsHint gone under typed digits
    // is Suggestions' own (the hint shows only with none typed); the description goes with the first digit, where the
    // model's stays until its next update. Asked off the main thread, the newest ask winning: its getCarrierConfig and
    // getServiceState are binder calls.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#updateDialpadHint
    var emergencyCallWarning by remember { mutableStateOf(false) }
    val hintUpdates = remember { MutableStateFlow(0) }
    LaunchedEffect(hintUpdates) {
        hintUpdates.collectLatest {
            emergencyCallWarning = withContext(Dispatchers.IO) { shouldShowEmergencyCallWarning(context) }
        }
    }
    fun updateDialpadHint() = hintUpdates.update { it + 1 }
    val digitsHint = if (emergencyCallWarning) "Emergency calling not available" else "Type a number or a name"
    val digitsContentDescription = digitsHint.takeIf { emergencyCallWarning && number.isEmpty() }
    // The hint updated each time the dialpad shows (its onResume) and at each change of the service state while it
    // shows, as SystemUI's TelephonyListenerManager (Apache-2.0) keeps its one TelephonyCallback registered on the main
    // executor while a listener wants it and unregisters it once none does: here the one listener is the dialpad shown
    // with READ_PHONE_STATE held (without it the warning never shows), nothing left registered once it leaves.
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/packages/SystemUI/src/com/android/systemui/telephony/TelephonyListenerManager.java#updateListening
    LifecycleResumeEffect(context) {
        val telephonyManager: TelephonyManager? = context.getSystemService(TelephonyManager::class.java)
        val telephonyCallback = object : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
            override fun onServiceStateChanged(serviceState: ServiceState) = updateDialpadHint()
        }
        var listening = false
        fun updateListening(hasAnyListeners: Boolean) {
            if (!listening && hasAnyListeners && telephonyManager != null) {
                listening = runCatching { telephonyManager.registerTelephonyCallback(context.mainExecutor, telephonyCallback) }.isSuccess
            } else if (listening && !hasAnyListeners && telephonyManager != null) {
                runCatching { telephonyManager.unregisterTelephonyCallback(telephonyCallback) }
                listening = false
            }
        }
        updateListening(hasAnyListeners = hasReadPhoneStatePermissions(context))
        updateDialpadHint()
        onPauseOrDispose { updateListening(hasAnyListeners = false) }
    }
    val recent = remember(calls, entries) {
        val index = PhoneIndex(entries)
        calls.asSequence().filter { !it.hidden && index.find(it.key) == null }
            .distinctBy { it.key.removePrefix("+").takeLast(9) }
            .take(100)
            .mapIndexed { i, c -> PhoneEntry(-(i + 1L), Numbers.format(context, c.number), c.number, T9.clean(c.number), null, false) }
            .toList()
    }
    val matches = remember(number, entries, recent) { T9.search(number, entries + recent) }

    // Held 2 to 9: the number given to that key, or the choice of one.
    val settings: SettingsStore = koinInject()
    var assigning by remember { mutableStateOf<Int?>(null) }

    // Waiting for the call permission, with the call it was asked for.
    var pendingCall by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val askCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val placed = pendingCall
        pendingCall = null
        if (granted && placed != null && placed()) onClose()
    }
    fun place(placed: () -> Boolean) {
        if (!Dialing.canCall(context)) {
            pendingCall = placed
            askCall.launch(Manifest.permission.CALL_PHONE)
            return
        }
        if (placed()) onClose() else haptics.reject()
    }
    fun call(target: String) {
        if (T9.clean(target).isEmpty()) {
            haptics.reject()
            return
        }
        if (Dialing.special(context, target)) {
            onClose()
            return
        }
        place { Dialing.call(context, target) }
    }
    fun voicemail() = place { Dialing.voicemail(context) }

    // The easter eggs: what is typed (1876, 76253, 555-01xx), and the key a held # lights.
    var egg by remember { mutableStateOf<DialEgg?>(null) }
    LaunchedEffect(number) { eggFor(number)?.let { egg = it } }
    var lit by remember { mutableStateOf<Char?>(null) }
    val eggScope = androidx.compose.runtime.rememberCoroutineScope()
    var wide by remember { mutableStateOf(false) }
    val suggestions: @Composable (Modifier) -> Unit = { modifier ->
        val shownEgg = egg
        if (shownEgg == DialEgg.SNAKE) EggStage(shownEgg, onDone = { egg = null; digits.clearText() })
        if (shownEgg != null && shownEgg != DialEgg.SNAKE) EggStage(shownEgg, onDone = { egg = null }, modifier = modifier)
        else Suggestions(
            typed = number,
            digitsHint = digitsHint,
            wide = wide,
            matches = matches,
            contactsAllowed = contactsAllowed,
            onAllowContacts = { askContacts.launch(Manifest.permission.READ_CONTACTS) },
            onCall = { call(it) },
            modifier = modifier
        )
    }
    // The keys write at the cursor, as DialpadFragment's keyPressed hands each key to the digits' onKeyDown
    // (Apache-2.0): the key's tone (none for + , ; as its switch), the key in place of the selection, or for Delete
    // the selection or the digit before the cursor taken out; a cursor left at the end of the text hides. With no
    // cursor placed, the selection is the end: the keys add there.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#keyPressed
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#removePreviousDigitIfPossible
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#afterTextChanged
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onClick
    // Its getTranslationY check (the fragment sliding) and performHapticFeedback are left out: the dialpad is a page
    // of its own and GlassKeypad buzzes each key.
    fun keyPressed(keyCode: Char) {
        tones.start(keyCode)
        digits.edit {
            when {
                keyCode != KEYCODE_DEL -> replace(selection.min, selection.max, keyCode.toString())
                !selection.collapsed -> delete(selection.min, selection.max)
                selection.min > 0 -> delete(selection.min - 1, selection.min)
            }
        }
        // If the cursor is at the end of the text we hide it.
        val length = digits.text.length
        if (length == digits.selection.start && length == digits.selection.end) {
            cursorVisible = false
        }
    }

    // A held key stands for its other character: the digit just before the cursor goes when it is the held key's,
    // once, for the one digit the key put in when it went down.
    fun removePreviousDigitIfPossible(digit: Char) {
        val currentPosition = digits.selection.start
        if (currentPosition > 0 && digit == digits.text[currentPosition - 1]) {
            digits.edit {
                selection = TextRange(currentPosition)
                delete(currentPosition - 1, currentPosition)
            }
        }
    }

    fun isDigitsEmpty(): Boolean = digits.text.isEmpty()

    // The digits emptied hide the cursor; the matches (its query listener) and Delete (updateDeleteButtonEnabledState)
    // follow the number by themselves. Its SpecialCharSequenceMgr.handleChars at every change is left out: a code
    // runs only when typed (onKey below).
    fun afterTextChanged(input: CharSequence) {
        if (input.isEmpty()) {
            cursorVisible = false
        }
    }
    LaunchedEffect(number) { afterTextChanged(number) }

    // A tap on the digits shows the cursor once there are digits.
    fun onClick() {
        if (!isDigitsEmpty()) {
            cursorVisible = true
        }
    }

    val keys: @Composable () -> Unit = {
        Keys(
            digits = digits,
            number = number,
            iso = iso,
            keyListener = keyListener,
            cursorVisible = cursorVisible,
            digitsContentDescription = digitsContentDescription,
            lit = lit,
            onKey = { key ->
                keyPressed(key)
                // As on every phone, a code works the moment it is typed.
                if (key == '#' || key == '*') {
                    if (Dialing.special(context, number)) digits.clearText()
                }
            },
            onKeyUp = { tones.stop() },
            onHeld = { key ->
                // The key already went in when it went down; held, it
                // stands for something else in its place.
                when {
                    key == '0' -> {
                        removePreviousDigitIfPossible('0')
                        keyPressed('+')
                    }
                    key == '*' -> {
                        removePreviousDigitIfPossible('*')
                        keyPressed(',')
                    }
                    // Held alone, # plays the Gran Vals on the keys.
                    key == '#' && number == "#" && lit == null -> {
                        digits.clearText()
                        eggScope.launch { GranVals.play { lit = it } }
                    }
                    key == '#' -> {
                        removePreviousDigitIfPossible('#')
                        keyPressed(';')
                    }
                    key == '1' && number == "1" -> {
                        digits.clearText()
                        voicemail()
                    }
                    key in '2'..'9' && number == key.toString() -> {
                        digits.clearText()
                        val digit = key - '0'
                        val target = settings.current.speedDial[digit]
                        if (target != null) place { Dialing.call(context, target) } else assigning = digit
                    }
                    else -> return@Keys false
                }
                true
            },
            onClick = { onClick() },
            // Paste as the field's toolbar pastes (TextFieldSelectionState's pasteAsPlainText): the clipboard's text in
            // place of the selection, through the digits' filter.
            onPaste = {
                paste(context)?.let { pasted ->
                    digits.edit { replace(selection.min, selection.max, keyListener.filter(pasted)) }
                }
            },
            onVoicemail = { voicemail() },
            onSos = { emergency -> place { Dialing.call(context, emergency) } },
            onDelete = { keyPressed(KEYCODE_DEL) },
            onClear = { digits.clearText() },
            // No digits: the last number dialled comes back into them; a second press calls it.
            onCall = { redial.handleDialButtonPressed(digits, call = { call(it) }, playTone = { haptics.reject() }) }
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        wide = maxWidth > 760.dp && maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            // The dialpad's own top, as Frontr's search page keeps its pinned top over its results: no back arrow (the
            // system back closes the dialpad, MainTabs' PredictiveBackHandler), the row keeps a round action's height
            // so the matches end under it, never up in the corner.
            // https://github.com/213YaZ786/Frontr/blob/main/app/src/main/java/com/frontr/app/feature/search/SearchScreen.kt#SearchScreen
            // not ported: its search field, Clear and results list (the dialpad's number and matches are its own)
            Row(
                Modifier.fillMaxWidth().heightIn(min = TopActionSize + 16.dp).padding(horizontal = PageGutter, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // A call going on (Add call): its island alone in the middle, as Google's Phone app shows only
                // its return-to-call bar over the keypad; the network chip would squeeze it (the user, 2026-10-30).
                // Otherwise the network the call would go over, before it is placed, in the same middle.
                val inCall = com.yaz.dialer.feature.call.ongoingCall() != null
                val cell: CellWatch = koinInject()
                val sims by cell.sims.collectAsState()
                if (inCall) com.yaz.dialer.feature.call.ReturnToCall()
                else sims.firstOrNull { it.isDefaultVoice }?.forCalls?.takeIf { it != Protocol.NONE }?.let { protocol ->
                    NetworkChip(protocol, CellProtection.protectionOf(protocol))
                }
            }
            // What scrolls up under the top fades out, never a hard clip (FloatingFrame's soft edge, the user 2026-11-01).
            val soft = Modifier.softTopEdge(height = { 0.dp }, strength = { 1f })
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageGutter), verticalAlignment = Alignment.CenterVertically) {
                    suggestions(Modifier.weight(1f).fillMaxSize().then(soft))
                    Spacer(Modifier.width(32.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { keys() }
                }
            } else {
                suggestions(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageGutter).then(soft))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { keys() }
            }
            Spacer(Modifier.height(16.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    assigning?.let { digit ->
        SpeedDialDialog(
            digit = digit,
            people = People.of(entries).sortedByDescending { it.starred },
            onPick = { picked ->
                settings.update { it.copy(speedDial = it.speedDial + (digit to picked)) }
                haptics.done()
                assigning = null
            },
            onDismiss = { assigning = null }
        )
    }
}

// LineageOS Dialer's redial (Apache-2.0, The Android Open Source Project): the call button with no digits recalls the
// last number dialled into the digits, the cursor at their end, and a second press calls it; with none it refuses. The
// number is asked each time the dialpad shows (its onResume) and freed before each query and when it leaves (its
// onPause), read off the main thread as the activity's getLastOutgoingCall reads CallLog.Calls.getLastOutgoingCall, and
// only with the call log's permission.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonPressed
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonClickWithEmptyDigits
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#queryLastOutgoingCall
// not ported: phoneIsCdma, isPhoneInUse, newFlashIntent (the CDMA flash: CDMA networks are shut down)
// not ported: updateDeleteButtonEnabledState (Delete follows the digits by itself)
// Its playTone(TONE_PROP_NACK) is the app's refusal, as call() refuses (haptics.reject); its PreCall.start and
// hideAndClearDialpad are call(), which places the call and closes the dialpad.
internal class LastNumberDialed(
    private val hasCallLogReadPermissions: () -> Boolean,
    private val getLastOutgoingCall: () -> String
) {
    var lastNumberDialed: String = EMPTY_NUMBER
        private set

    // Since we are going to query again, free stale number (its onPause).
    fun clear() {
        lastNumberDialed = EMPTY_NUMBER
    }

    suspend fun queryLastOutgoingCall() {
        lastNumberDialed = EMPTY_NUMBER
        if (!hasCallLogReadPermissions()) {
            return
        }
        val number = withContext(Dispatchers.IO) { runCatching { getLastOutgoingCall() }.getOrDefault(EMPTY_NUMBER) }
        // If the dialpad has already left since this query started there is no point doing anything here.
        if (!currentCoroutineContext().isActive) {
            return
        }
        lastNumberDialed = number
    }

    fun handleDialButtonPressed(digits: TextFieldState, call: (String) -> Unit, playTone: () -> Unit) {
        if (digits.text.isEmpty()) { // No number entered.
            // No real call made, so treat it as a click
            handleDialButtonClickWithEmptyDigits(digits, playTone)
        } else {
            val number = digits.text.toString()
            call(number)
        }
    }

    fun handleDialButtonClickWithEmptyDigits(digits: TextFieldState, playTone: () -> Unit) {
        if (lastNumberDialed.isNotEmpty()) {
            // Recall the last number dialed, and move the cursor to the end of the digits string, so you'll be able
            // to delete digits using the Delete button (just as if you had typed the number manually).
            digits.setTextAndPlaceCursorAtEnd(lastNumberDialed)
        } else {
            // There's no "last number dialed" or the background query is still running.
            playTone()
        }
    }
}

private const val EMPTY_NUMBER = ""

// LineageOS Dialer's DigitsEditText (Apache-2.0, The Android Open Source Project): the number as a text the keys and
// Android's own text toolbar edit, never the soft keyboard (setShowSoftInputOnFocus(false)). In Compose a
// BasicTextField on the screen's TextFieldState inside DisableSoftKeyboard below, an InterceptPlatformTextInput whose
// interceptor never starts the input method. A tap places the cursor; focused or held, the field gives the toolbar of
// Compose's TextFieldSelectionState: Paste with text on the clipboard (canShowPasteMenuItem), Cut and Copy on a
// selection (isCutAllowed, isCopyAllowed), Select all while not all is selected (canShowSelectAllMenuItem).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/dialpadview/DigitsEditText.java#DigitsEditText
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/src/commonMain/kotlin/androidx/compose/ui/platform/PlatformTextInputModifierNode.kt#InterceptPlatformTextInput
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/input/internal/selection/TextFieldSelectionState.kt#canShowPasteMenuItem
// The decorator is the whole box, as androidx's BasicTextFieldDecoratorSample: a long press on its free space is the
// field's, so the empty box gives Paste too.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/BasicTextFieldSamples.kt#BasicTextFieldDecoratorSample
// not ported: onFocusChanged, onTouchEvent (they hide a keyboard the interceptor never lets show)
// not ported: InterceptPlatformTextInput (Compose's own, called as it is), canShowPasteMenuItem (Compose's toolbar)
// not ported: BasicTextFieldDecoratorSample (the sample's mail field)
@Composable
private fun DigitsEditText(
    digits: TextFieldState,
    number: String,
    iso: String,
    keyListener: InputTransformation,
    cursorVisible: Boolean,
    contentDescription: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    // The digits as LineageOS's ResizingTextEditText draws them: at their original size (displaySmall) while they
    // fit, shrunk to the width on every change of the text (onTextChanged) and of the width (onSizeChanged), never
    // under dialpad_digits_text_min_size (24 sp), by resizeText below: BasicTextField has no autoSize.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/widget/ResizingTextEditText.java#onTextChanged
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/dialpadview/res/values/dimens.xml#dialpad_digits_text_min_size
    // not ported: onTextChanged, onSizeChanged (the size is remembered against the text and the width)
    val style = MaterialTheme.typography.displaySmall
    val measurer = rememberTextMeasurer()
    var width by remember { mutableIntStateOf(0) }
    val shown = remember(number, iso) { DialFormat.asYouType(number, iso) }
    val textSize = remember(shown, width, style) { resizeText(measurer, shown, style, width, minTextSize = 24.sp) }
    // A tap on the digits shows the cursor (onClick), a long press too (onLongClick).
    val interactionSource = remember { MutableInteractionSource() }
    val click by rememberUpdatedState(onClick)
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { if (it is PressInteraction.Press) click() }
    }
    // Past the minimum the end stays in view, as the EditText keeps its hidden cursor there; a cursor shown is followed
    // by the field itself (TextFieldCoreModifier's updateScrollState scrolls only to a cursor it draws).
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/input/internal/TextFieldCoreModifier.kt#updateScrollState
    // not ported: updateScrollState (Compose's own)
    val scrollState = rememberScrollState()
    LaunchedEffect(scrollState, cursorVisible) {
        if (!cursorVisible) {
            snapshotFlow { scrollState.maxValue }.collect { if (it in 1 until Int.MAX_VALUE) scrollState.scrollTo(it) }
        }
    }
    val outputTransformation = remember(iso) { PhoneNumberOutputTransformation(iso) }
    DisableSoftKeyboard {
        BasicTextField(
            state = digits,
            // updateDialpadHint's digits.setContentDescription(hint), none otherwise (its setContentDescription(null)).
            modifier = Modifier.fillMaxWidth().then(
                if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
            ),
            inputTransformation = keyListener,
            textStyle = style.copy(
                fontSize = textSize,
                color = style.color.takeOrElse { LocalContentColor.current },
                textAlign = TextAlign.Center
            ),
            lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(if (cursorVisible) MaterialTheme.colorScheme.primary else Color.Unspecified),
            outputTransformation = outputTransformation,
            scrollState = scrollState,
            decorator = { innerTextField ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter).onSizeChanged { width = it.width }
                    ) { innerTextField() }
                    if (number.isNotEmpty()) {
                        // Emergency numbers say so, in red, before they are dialled.
                        val emergency = remember(number) { isEmergency(context, number) }
                        // The line under the number always holds one labelLarge line, whatever it shows, and its words
                        // only fade: the number never moves.
                        val lineHeight = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
                        val emergencyAlpha by animateFloatAsState(
                            if (emergency) 1f else 0f,
                            MaterialTheme.motionScheme.defaultEffectsSpec(),
                            label = "emergency"
                        )
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 2.dp).heightIn(min = lineHeight)) {
                            // Where it rings, and the time there when it is not the same.
                            if (!emergency) com.yaz.dialer.ui.component.PlaceLine(number, known = false, small = true)
                            if (emergency || emergencyAlpha > 0f) {
                                Text(
                                    "Emergency call",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.graphicsLayer { alpha = emergencyAlpha }
                                )
                            }
                        }
                    }
                }
            }
        )
    }
}

// androidx's disableSoftKeyboardSample (Apache-2.0): the soft keyboard disabled for any text field within its content.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/samples/src/main/java/androidx/compose/ui/samples/PlatformTextInputModifierNodeSample.kt#disableSoftKeyboardSample
// not ported: disableSoftKeyboardSample (the sample around DisableSoftKeyboard)
@Composable
private fun DisableSoftKeyboard(disable: Boolean = true, content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            // If this flag is changed while an input session is active, a new lambda instance
            // that captures the new value will be passed to InterceptPlatformTextInput, which
            // will automatically cancel the session upstream and restart it with this new
            // interceptor.
            if (!disable) {
                // Forward the request to the system.
                nextHandler.startInputMethod(request)
            } else {
                // This function has to return Nothing, and since we don't have any work to do
                // in this case, we just suspend until cancelled.
                awaitCancellation()
            }
        },
        content = content,
    )
}

// LineageOS's ViewUtil.resizeText (Apache-2.0): the text measured at its original size; when the width over it is a
// ratio of 1 or less, the original size times the ratio, never under the minimum. A width of 0 (not laid out yet)
// keeps the original size.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/util/ViewUtil.java#resizeText
private fun resizeText(measurer: TextMeasurer, text: String, style: TextStyle, width: Int, minTextSize: TextUnit): TextUnit {
    val originalTextSize = style.fontSize
    if (width == 0) {
        return originalTextSize
    }
    val ratio = width / measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toFloat()
    if (ratio <= 1.0f) {
        return maxOf(minTextSize.value, originalTextSize.value * ratio).sp
    }
    return originalTextSize
}

// Delete, as keyPressed's KeyEvent.KEYCODE_DEL: a character no key holds.
private const val KEYCODE_DEL = '\b'

// What goes into the digits, pasted or typed on a keyboard, as LineageOS's UnicodeDialerKeyListener filters it
// (Apache-2.0): each change of the text, from the last, as androidx's BasicTextFieldChangeReverseIterationSample walks
// them, replaced by its filtered text.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#filter
// https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/text/method/NumberKeyListener.java#L55-L101
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/BasicTextFieldSamples.kt#BasicTextFieldChangeReverseIterationSample
// A number written among words is first looked for by libphonenumber's findNumbers (Apache-2.0), in [defaultRegion]
// (the country the app reads numbers in, Numbers.countryIso): the first one found keeps its rawString and its
// post-dial part, the labels around it dropped, so "Tel: +33 6 12 34 56 78 (mobile)" and "+33 6 12 34 56 78 (mobile)"
// are +33612345678.
// Only when none is found do keypad letters become digits, and only in a vanity number, libphonenumber's
// isAlphaNumber (three digits first, three letters or more): "1-800-FLOWERS" is 18003569377. LineageOS converts every
// letter (on keys and on a dial intent's number alike) and cannot tell a label from a vanity number.
// https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#findNumbers
// https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#isAlphaNumber
// not ported: BasicTextFieldChangeReverseIterationSample (the sample's insert mode)
// not ported: findNumbers, isAlphaNumber (libphonenumber's own, called as they are)
private class UnicodeDialerKeyListener(private val defaultRegion: String) : InputTransformation {

    // What a number dialled from here holds, as the dialpad's paste kept: digits, + * # and the pause and wait , ;
    private val CHARACTERS = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '+', '*', '#', ',', ';')

    override fun TextFieldBuffer.transformInput() {
        changes.forEachChangeReversed { range, _ ->
            if (!range.collapsed) {
                val source = asCharSequence().substring(range.start, range.end)
                val filtered = filter(source)
                if (filtered != source) replace(range.start, range.end, filtered)
            }
        }
    }

    // UnicodeDialerKeyListener#filter: Unicode digits (Arabic-Indic, Persian, Devanagari...) made ASCII by
    // replaceUnicodeDigits, character for character. A text without a letter is kept whole, as the model keeps it:
    // only words need a search. With words, the number found in the text (findNumbers' first match, its rawString)
    // and what follows it to dial (Android's extractPostDialPortion of the rest: its pauses, waits and their tones,
    // so "Dial-in: +1 650 253 0000,,123456# (code)" keeps ,,123456#); else a vanity number's letters by
    // convertKeypadLettersToDigits. Then DialerKeyListener's NumberKeyListener#filter keeps the accepted characters,
    // counting down from the end.
    // https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/telephony/java/android/telephony/PhoneNumberUtils.java#extractPostDialPortion
    // https://raw.githubusercontent.com/google/libphonenumber/master/java/libphonenumber/src/com/google/i18n/phonenumbers/PhoneNumberUtil.java#findNumbers
    // not ported: extractPostDialPortion (Android's own, called as it is), findNumbers (libphonenumber's own)
    fun filter(source: String): String {
        val unicode = PhoneNumberUtils.replaceUnicodeDigits(source)
        val util = PhoneNumberUtil.getInstance()
        val match = if (unicode.any { it.isLetter() }) util.findNumbers(unicode, defaultRegion).firstOrNull() else null
        val converted = when {
            match != null -> match.rawString() + PhoneNumberUtils.extractPostDialPortion(unicode.substring(match.end()))
            util.isAlphaNumber(unicode) -> PhoneNumberUtils.convertKeypadLettersToDigits(unicode)
            else -> unicode
        }
        var i = 0
        while (i < converted.length && ok(CHARACTERS, converted[i])) i++
        // It was all OK.
        if (i == converted.length) return converted
        val filtered = StringBuilder(converted)
        // Only count down to i because the chars before that were all OK.
        for (j in converted.length - 1 downTo i) {
            if (!ok(CHARACTERS, converted[j])) filtered.deleteCharAt(j)
        }
        return filtered.toString()
    }

    // NumberKeyListener#ok
    private fun ok(accept: CharArray, c: Char): Boolean = accept.contains(c)
}

// The grouping as the number is typed, for the eye only: androidx's BasicTextFieldOutputTransformationSample
// (Apache-2.0) inserts a phone number's separators into what is shown while the state keeps the digits; here each
// separator goes where DialFormat's AsYouTypeFormatter puts it. An insert is a place the cursor steps over, Compose
// mapping it back to the digits; a result that is not the digits in their order is shown raw.
// https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/samples/src/main/java/androidx/compose/foundation/samples/BasicTextFieldSamples.kt#BasicTextFieldOutputTransformationSample
// not ported: BasicTextFieldOutputTransformationSample (the sample's field and its pad, no placeholder here)
@Stable
private data class PhoneNumberOutputTransformation(private val iso: String) : OutputTransformation {
    override fun TextFieldBuffer.transformOutput() {
        val digits = asCharSequence().toString()
        val formatted = DialFormat.asYouType(digits, iso)
        var matched = 0
        for (c in formatted) if (matched < digits.length && c == digits[matched]) matched++
        if (formatted == digits || matched != digits.length) return
        var index = 0
        for (c in formatted) {
            if (index < length && charAt(index) == c) index++ else insert(index++, c.toString())
        }
    }
}

// The Paste pill shows for a phone number on the clipboard alone, read from its description (no clip read, so
// Android's notice that the app pasted never shows for a look): the text classifier's verdict, ClipDescription's
// getConfidenceScore for TextClassifier.TYPE_PHONE once getClassificationStatus is CLASSIFICATION_COMPLETE (AOSP,
// Apache-2.0). Read again at ON_RESUME, when the window takes the focus (ClipboardService answers only the app in
// focus, clipboardAccessAllowed) and at each change of the clip, which ClipboardService announces again once the
// classifier is done (applyClassificationAndSendBroadcastLocked); the listener goes when the box fills or the screen
// leaves.
// https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/content/ClipDescription.java#getConfidenceScore
// https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/services/core/java/com/android/server/clipboard/ClipboardService.java#L1317-L1405
// https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/services/core/java/com/android/server/clipboard/ClipboardService.java#L1157-L1167
// not ported: getConfidenceScore (the platform's, called as it is)
// not ported: clipboardAccessAllowed, applyClassificationAndSendBroadcastLocked (the system's own)
@Composable
private fun rememberPhoneClip(): Boolean {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    var pasteable by remember { mutableStateOf(hasPhoneNumber(clipboard)) }
    LifecycleResumeEffect(clipboard) {
        pasteable = hasPhoneNumber(clipboard)
        onPauseOrDispose {}
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) pasteable = hasPhoneNumber(clipboard) }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { pasteable = hasPhoneNumber(clipboard) }
        clipboard?.addPrimaryClipChangedListener(listener)
        onDispose { clipboard?.removePrimaryClipChangedListener(listener) }
    }
    return pasteable
}

private fun hasPhoneNumber(clipboard: ClipboardManager?): Boolean = runCatching {
    val description = clipboard?.primaryClipDescription
    description != null && description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
        description.getConfidenceScore(TextClassifier.TYPE_PHONE) >= 0.5f
}.getOrDefault(false)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Keys(
    digits: TextFieldState,
    number: String,
    iso: String,
    keyListener: InputTransformation,
    cursorVisible: Boolean,
    digitsContentDescription: String?,
    lit: Char?,
    onKey: (Char) -> Unit,
    onKeyUp: () -> Unit,
    onHeld: (Char) -> Boolean,
    onClick: () -> Unit,
    onPaste: () -> Unit,
    onVoicemail: () -> Unit,
    onSos: (String) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onCall: () -> Unit
) {
    val haptics = rememberHaptics()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 440.dp)) {
        // The number, a field the keys write into. Before anything is typed, Voicemail and SOS stand over it, and Paste
        // when the clipboard holds a phone number; around them a long press is the field's, Android's Paste.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            DigitsEditText(digits, number, iso, keyListener, cursorVisible, digitsContentDescription, onClick)
            if (number.isEmpty()) {
                // Centred, a pill goes under the others when they do not fit (the 200 % font), as the call screen's
                // status row: https://developer.android.com/develop/ui/compose/layouts/flow
                val pasteable = rememberPhoneClip()
                // Each icon and its gap as Material sizes them for the button's height (a QuietButton is a text button
                // of ButtonDefaults.MinHeight).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#iconSizeFor
                val iconSize = ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)
                val iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)
                FlowRow(
                    modifier = Modifier.padding(horizontal = PageGutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    QuietButton(onClick = {
                        haptics.tick()
                        onVoicemail()
                    }) {
                        Icon(AppIcons.Voicemail, contentDescription = null, modifier = Modifier.size(iconSize))
                        Spacer(Modifier.width(iconSpacing))
                        Text("Voicemail")
                    }
                    if (pasteable) {
                        QuietButton(onClick = onPaste) {
                            Icon(AppIcons.ContentPaste, contentDescription = null, modifier = Modifier.size(iconSize))
                            Spacer(Modifier.width(iconSpacing))
                            Text("Paste")
                        }
                    }
                    SosButton(onCall = onSos)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassKeypad(
            onPress = onKey,
            onRelease = onKeyUp,
            onLongPress = onHeld,
            voicemail = true,
            lit = lit
        )
        Spacer(Modifier.height(20.dp))
        // The call row keeps the keys' columns when the keys grow with the font.
        val keySide = keypadKeySide()
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Spacer(Modifier.size(keySide))
            // No halo around it, as the call screen's buttons: the glass lives inside its shape.
            GlassCallButton(icon = AppIcons.Call, label = "Call", color = customColors().answerFill.accent, contentColor = customColors().answerFill.onAccent, size = keySide, onClick = onCall)
            // Backspace: a tap takes the last digit, held it clears the number.
            val glass = LocalGlass.current
            val base = Modifier.size(keySide).clip(CircleShape)
            if (number.isEmpty()) {
                Spacer(Modifier.size(keySide))
                return@Row
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = (if (glass != null) base.glassZone(CircleShape, glass, lens = 1f) else base)
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = "Delete",
                        onLongClickLabel = "Clear",
                        onClick = {
                            haptics.tick()
                            onDelete()
                        },
                        onLongClick = {
                            haptics.firm()
                            onClear()
                        }
                    )
            ) {
                Icon(AppIcons.Backspace, contentDescription = "Delete", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The clipboard's first item as text, as the text field's paste reads it; null when there is none. */
private fun paste(context: Context): String? {
    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
    return clip.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}

/** The contacts the typed digits match, each a pane of glass that calls on a tap. */
@Composable
private fun Suggestions(
    typed: String,
    digitsHint: String,
    wide: Boolean,
    matches: List<T9Match>,
    contactsAllowed: Boolean,
    onAllowContacts: () -> Unit,
    onCall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!contactsAllowed) {
        Box(modifier, contentAlignment = Alignment.BottomCenter) {
            // A zone on the page: Material 3's extra large corner (ShapeDefaults,
            // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
            ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text(
                        "Find your contacts as you type",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "Dialer reads them on this phone only.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    BoldButton(onClick = onAllowContacts) { Text("Allow contacts") }
                }
            }
        }
        return
    }
    if (typed.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            // The hint fits the room the keys and their pills leave (Voicemail, Paste and SOS on two rows at the 200 %
            // font): Compose's TextAutoSize.StepBased takes the largest size that fits, from its style's size down to
            // the suite's 14 sp floor, never cut, never an ellipsis.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
            // not ported: StepBased (Compose's own, called as it is)
            val style = MaterialTheme.typography.bodyLarge
            Text(
                digitsHint,
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = style.fontSize)
            )
        }
        return
    }
    // On a phone from the bottom up, so the best match sits right above the
    // number; on a wide window, beside the keys, top down as one reads.
    LazyColumn(
        modifier = modifier,
        reverseLayout = !wide,
        verticalArrangement = Arrangement.spacedBy(10.dp, if (wide) Alignment.Top else Alignment.Bottom),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        items(matches, key = { "${it.entry.contactId}/${it.entry.digits}" }) { match ->
            MatchRow(match, typed = typed, onCall = { onCall(match.entry.number) })
        }
    }
}

@Composable
private fun MatchRow(match: T9Match, typed: String, onCall: () -> Unit) {
    val haptics = rememberHaptics()
    ZoneSurface(
        shape = ShapeDefaults.ExtraLarge,
        onClick = {
            haptics.tick()
            onCall()
        },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            ZoneSurface(shape = CircleShape, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        match.entry.name.firstOrNull { it.isLetter() }?.uppercase() ?: "#",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                val accent = MaterialTheme.colorScheme.primary
                Text(
                    when {
                        match.entry.contactId < 0 -> highlightNumber(match.entry.name, typed, accent)
                        match.inName -> highlightName(match.entry.name, typed, accent)
                        else -> AnnotatedString(match.entry.name)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    when {
                        match.entry.contactId < 0 -> AnnotatedString("Recent call")
                        match.inName -> AnnotatedString(match.entry.number)
                        else -> highlightNumber(match.entry.number, typed, accent)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(AppIcons.Call, contentDescription = "Call", tint = customColors().answer.accent)
        }
    }
}

/** The name with the letters the typed keys stand for, at the start of the word they matched, in [accent]. */
private fun highlightName(name: String, typed: String, accent: Color): AnnotatedString {
    val query = T9.clean(typed).removePrefix("+")
    return buildAnnotatedString {
        append(name)
        var start = 0
        for (word in name.split(Regex("(?<=[\\s\\-_.])"))) {
            val bare = word.trimEnd(' ', '-', '_', '.')
            if (T9.digitsOf(bare).startsWith(query)) {
                // Letters with no key (an apostrophe) count for nothing, so
                // walk the word until the typed digits are covered.
                var covered = 0
                var end = start
                while (end < start + bare.length && covered < query.length) {
                    if (T9.digitsOf(name[end].toString()).isNotEmpty()) covered++
                    end++
                }
                addStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold), start, end)
                break
            }
            start += word.length
        }
    }
}

/** The number with the digits that matched what was typed, in [accent], spaces and signs skipped over. */
private fun highlightNumber(number: String, typed: String, accent: Color): AnnotatedString {
    val query = T9.clean(typed).removePrefix("+")
    return buildAnnotatedString {
        append(number)
        if (query.isEmpty()) return@buildAnnotatedString
        val positions = number.indices.filter { number[it].isDigit() }
        val digits = positions.joinToString("") { number[it].toString() }
        val at = digits.indexOf(query)
        if (at >= 0) {
            addStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold), positions[at], positions[at + query.length - 1] + 1)
        }
    }
}

private val KnownEmergency = setOf("112", "911", "999", "000", "15", "17", "18", "114", "115", "119", "110", "100", "101", "102", "108", "190", "193")

/** The phone's own list when it gives one, else the usual numbers. */
private fun isEmergency(context: Context, number: String): Boolean {
    if (number.length < 2 || number.length > 4) return false
    return runCatching { context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number) }.getOrNull()
        ?: (number in KnownEmergency)
}

/**
 * Only show the "emergency call not available" warning when on wifi call and carrier requires it: LineageOS Dialer's
 * DialpadFragment#shouldShowEmergencyCallWarning (Apache-2.0, The Android Open Source Project), kept apart so its cases
 * are tested. Its switch's default throws an AssertionError on an unknown state; here an unknown state, or none read,
 * is false, the hint left as it is. Binder calls: asked off the main thread (updateDialpadHint in DialpadScreen).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#shouldShowEmergencyCallWarning
 * Its KEY_EMERGENCY_NOTIFICATION_DELAY_INT, a hidden key copied there, is CarrierConfigManager's own since API 30.
 */
@SuppressLint("MissingPermission")
internal fun shouldShowEmergencyCallWarning(context: Context): Boolean {
    if (!hasReadPhoneStatePermissions(context)) {
        return false
    }
    val telephonyManager = context.getSystemService(TelephonyManager::class.java) ?: return false
    val config: PersistableBundle? = runCatching { telephonyManager.carrierConfig }.getOrNull()
    // A delay of -1 means wifi emergency call is available/the warning is not required.
    if (config == null || config.getInt(CarrierConfigManager.KEY_EMERGENCY_NOTIFICATION_DELAY_INT, -1) == -1) {
        return false
    }

    // TelephonyManager.getVoiceNetworkType() Doesn't always return NETWORK_TYPE_IWLAN when on wifi.
    // other wifi calling checks are hidden API. Emergency calling is not available without service
    // regardless of the wifi state so this check is omitted.

    return when (runCatching { telephonyManager.serviceState }.getOrNull()?.state) {
        ServiceState.STATE_OUT_OF_SERVICE,
        ServiceState.STATE_POWER_OFF -> true
        ServiceState.STATE_EMERGENCY_ONLY,
        ServiceState.STATE_IN_SERVICE -> false
        else -> false
    }
}

// LineageOS Dialer's PermissionsUtil (Apache-2.0): READ_PHONE_STATE held, checked as its hasPermission checks one.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasReadPhoneStatePermissions
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasPermission
private fun hasReadPhoneStatePermissions(context: Context): Boolean =
    hasPermission(context, Manifest.permission.READ_PHONE_STATE)

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
