package com.yaz.dialer.feature.dialpad

import kotlinx.coroutines.Dispatchers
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
import android.telephony.PhoneNumberFormattingTextWatcher
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.text.Editable
import android.text.Selection
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.method.DialerKeyListener
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.resolveAsTypeface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.KeyTones
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.ui.component.ContactGridTopRow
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
import java.util.Locale
import java.util.regex.Pattern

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
    // The country the app reads numbers in (the network's, else the language's), the model's getCurrentCountryIso:
    // the digits grouped as it writes them.
    val iso = remember { Numbers.countryIso(context) }
    // The number the dialpad opens with goes in as fillDigitsIfNecessary puts a dial intent's number: its Unicode
    // digits and keypad letters made digits, then put in the digits by setFormattedDigits (onCreateView below).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/dialer/dialpadview/DialpadFragment.java#fillDigitsIfNecessary
    fun fillDigitsIfNecessary(data: String): String =
        PhoneNumberUtils.convertKeypadLettersToDigits(PhoneNumberUtils.replaceUnicodeDigits(data))
    // The digits' text as the model's afterTextChanged hands it to its dialpadQueryListener: the number the screen
    // reads (the matches, the place, the eggs, Delete). Saved with the screen, so a digits widget made again (the
    // layout turned wide, the activity made again) is filled back from it, as the model's freezesText keeps it.
    var number by rememberSaveable(initial) { mutableStateOf(fillDigitsIfNecessary(initial)) }
    // Whether the digits were filled once (setFormattedDigits); a widget made again gets the text back as it was.
    var digitsFilled by rememberSaveable(initial) { mutableStateOf(false) }
    // The number without its separators, as the model's SpecialCharSequenceMgr reads the digits (stripSeparators):
    // what the place, the emergency line and the eggs compare.
    val dialString = PhoneNumberUtils.stripSeparators(number).orEmpty()
    // The digits widget, LineageOS's DigitsEditText (the model's dialpadView.getDigits(), its getDigitsWidget()): made
    // by the field's factory (onCreateView below), null while none is shown.
    var digitsWidget by remember { mutableStateOf<DigitsEditText?>(null) }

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
    LaunchedEffect(dialString) { eggFor(dialString)?.let { egg = it } }
    var lit by remember { mutableStateOf<Char?>(null) }
    val eggScope = androidx.compose.runtime.rememberCoroutineScope()
    var wide by remember { mutableStateOf(false) }

    // LineageOS's clearDialpad: the digits emptied.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#clearDialpad
    fun clearDialpad() {
        val digits = digitsWidget
        if (digits != null) {
            digits.text.clear()
        }
    }

    val suggestions: @Composable (Modifier) -> Unit = { modifier ->
        val shownEgg = egg
        if (shownEgg == DialEgg.SNAKE) EggStage(shownEgg, onDone = { egg = null; clearDialpad() })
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
    // LineageOS's keyPressed (Apache-2.0): the key's tone, then the key handed to the digits' onKeyDown as a KeyEvent,
    // so their key listener writes it at the cursor in place of the selection, and Delete (KEYCODE_DEL) takes the
    // selection or the digit before the cursor; a cursor left at the end of the text hides.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#keyPressed
    // Its getView() check is the digits widget's (none shown, no key goes in). Its getTranslationY check (the fragment
    // sliding) and performHapticFeedback are left out: the dialpad is a page of its own and GlassKeypad buzzes each
    // key. Its playTone(TONE_DTMF_n, TONE_LENGTH_INFINITE) is KeyTones' start, which plays until the key goes up.
    fun keyPressed(keyCode: Int) {
        val digits = digitsWidget ?: return
        when (keyCode) {
            KeyEvent.KEYCODE_1 -> tones.start('1')
            KeyEvent.KEYCODE_2 -> tones.start('2')
            KeyEvent.KEYCODE_3 -> tones.start('3')
            KeyEvent.KEYCODE_4 -> tones.start('4')
            KeyEvent.KEYCODE_5 -> tones.start('5')
            KeyEvent.KEYCODE_6 -> tones.start('6')
            KeyEvent.KEYCODE_7 -> tones.start('7')
            KeyEvent.KEYCODE_8 -> tones.start('8')
            KeyEvent.KEYCODE_9 -> tones.start('9')
            KeyEvent.KEYCODE_0 -> tones.start('0')
            KeyEvent.KEYCODE_POUND -> tones.start('#')
            KeyEvent.KEYCODE_STAR -> tones.start('*')
            else -> {}
        }

        val event = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        digits.onKeyDown(keyCode, event)

        // If the cursor is at the end of the text we hide it.
        val length = digits.length()
        if (length == digits.selectionStart && length == digits.selectionEnd) {
            digits.isCursorVisible = false
        }
    }

    // LineageOS's onPressed: a key gone down, by its view, typed through keyPressed; a key gone up stops its tone. The
    // view is GlassKeypad's key, by its character; GlassKeypad's release does not say which key (null here).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onPressed
    // not ported: pressedDialpadKeys (GlassKeypad reports a release without its key, and a long press only while its
    // key is held by touch: the tone stops at each release)
    fun onPressed(view: Char?, pressed: Boolean) {
        if (pressed) {
            when (view) {
                '1' -> keyPressed(KeyEvent.KEYCODE_1)
                '2' -> keyPressed(KeyEvent.KEYCODE_2)
                '3' -> keyPressed(KeyEvent.KEYCODE_3)
                '4' -> keyPressed(KeyEvent.KEYCODE_4)
                '5' -> keyPressed(KeyEvent.KEYCODE_5)
                '6' -> keyPressed(KeyEvent.KEYCODE_6)
                '7' -> keyPressed(KeyEvent.KEYCODE_7)
                '8' -> keyPressed(KeyEvent.KEYCODE_8)
                '9' -> keyPressed(KeyEvent.KEYCODE_9)
                '0' -> keyPressed(KeyEvent.KEYCODE_0)
                '#' -> keyPressed(KeyEvent.KEYCODE_POUND)
                '*' -> keyPressed(KeyEvent.KEYCODE_STAR)
                else -> {}
            }
        } else {
            tones.stop()
        }
    }

    // LineageOS's removePreviousDigitIfPossible: the digit just before the cursor taken out, iff the cursor is not at
    // index 0 and that digit is the one given.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#removePreviousDigitIfPossible
    fun removePreviousDigitIfPossible(digit: Char) {
        val digits = digitsWidget ?: return
        val currentPosition = digits.selectionStart
        if (currentPosition > 0 && digit == digits.text[currentPosition - 1]) {
            digits.setSelection(currentPosition)
            digits.text.delete(currentPosition - 1, currentPosition)
        }
    }

    // LineageOS's isDigitsEmpty: true if the widget with the phone number digits is empty.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#isDigitsEmpty
    fun isDigitsEmpty(): Boolean = (digitsWidget?.length() ?: 0) == 0

    // The model's handleDialButtonPressed on the digits widget (LastNumberDialed below).
    fun handleDialButtonPressed() {
        val digits = digitsWidget ?: return
        redial.handleDialButtonPressed(digits, call = { call(it) }, playTone = { haptics.reject() })
    }

    // LineageOS's onClick: the call button calls (handleDialButtonPressed, after its haptic), Delete takes the digit
    // before the cursor (keyPressed(KEYCODE_DEL)), a tap on the digits shows the cursor once there are digits. The
    // view by its id, R.id.*: DIAL_BUTTON, DELETE_BUTTON and DIGITS below.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onClick
    // Its performHapticFeedback(VIRTUAL_KEY) is the app's haptics.tick().
    // not ported: overflowPopupMenu (its dialpad_overflow branch: the dialpad's menu is point 18)
    fun onClick(view: Char) {
        val resId = view
        if (resId == DIAL_BUTTON) {
            haptics.tick()
            handleDialButtonPressed()
        } else if (resId == DELETE_BUTTON) {
            keyPressed(KeyEvent.KEYCODE_DEL)
        } else if (resId == DIGITS) {
            if (!isDigitsEmpty()) {
                digitsWidget?.isCursorVisible = true
            }
        }
    }

    // LineageOS's onLongClick: Delete held clears the digits; 1 held with no digits, "1" or "11" calls the voicemail,
    // those 1s taken out first; 0 held takes out the 0s it put in and types +; the digits held show the cursor and
    // return false, so the long press goes on to Android's own (TextView's text toolbar: Paste with text on the
    // clipboard, Cut, Copy and Select all with digits). Other views: false.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
    // Its voicemail call is the app's voicemail() (Dialing.voicemail, Telecom's own call to the voicemail, which
    // chooses the SIM and refuses without service).
    // not ported: getSubscriptionPhoneAccounts, getDefaultOutgoingPhoneAccount, isVoicemailAvailable, ErrorDialogFragment
    // (the SIM choice and the airplane mode and not ready dialogs: Telecom's own for the voicemail call)
    // not ported: pressedDialpadKeys (GlassKeypad calls a long press only while its key is held by touch)
    fun onLongClick(view: Char): Boolean {
        val digits = digitsWidget ?: return false
        val id = view
        if (id == DELETE_BUTTON) {
            digits.text.clear()
            return true
        } else if (id == '1') {
            // For non-talkback users: check for empty
            // For linear navigation users: check for "1"
            // For explore by touch users: check for "11"
            if (isDigitsEmpty() ||
                TextUtils.equals(digits.text, "1") ||
                TextUtils.equals(digits.text, "11")
            ) {
                // We'll try to initiate voicemail and thus we want to remove irrelevant string.
                removePreviousDigitIfPossible('1')
                removePreviousDigitIfPossible('1')
                voicemail()
                return true
            }
            return false
        } else if (id == '0') {
            // The zero key is held by touch: remove the '0' that was input when the key was first pressed.
            removePreviousDigitIfPossible('0')
            removePreviousDigitIfPossible('0')
            keyPressed(KeyEvent.KEYCODE_PLUS)
            tones.stop()
            return true
        } else if (id == DIGITS) {
            digits.isCursorVisible = true
            return false
        }
        return false
    }

    // The digits' look from the theme: the type scale's displaySmall for the model's dialpad_digits_text_size, its
    // typeface for the model's body font (textStyle normal), the content colour for its dialpad_text_color; the
    // model's dialpad_digits_text_min_size (24sp) and the row's dialpad_digits_height (60dp), its minimum height here.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/values/dimens.xml#L23
    val digitsStyle = MaterialTheme.typography.displaySmall
    val density = LocalDensity.current
    val digitsTextSize = with(density) { digitsStyle.fontSize.toPx() }
    val digitsMinTextSize = with(density) { 24.sp.toPx() }
    val digitsHeight = with(density) { 60.dp.roundToPx() }
    val digitsTextColor = digitsStyle.color.takeOrElse { LocalContentColor.current }
    val digitsTypeface by LocalFontFamilyResolver.current.resolveAsTypeface(
        digitsStyle.fontFamily, digitsStyle.fontWeight ?: FontWeight.Normal
    )
    val formatterScope = androidx.compose.runtime.rememberCoroutineScope()

    // DialpadView's setCanDigitsBeEdited, the digits' part: clickable, long clickable, focusable in touch mode, the
    // cursor hidden.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadView.java#setCanDigitsBeEdited
    // not ported: deleteButton, overflowMenuButton (their visibility: Keys' Delete shows with digits, no menu yet)
    fun setCanDigitsBeEdited(digits: EditText, canBeEdited: Boolean) {
        digits.isClickable = canBeEdited
        digits.isLongClickable = canBeEdited
        digits.isFocusableInTouchMode = canBeEdited
        digits.isCursorVisible = false
    }

    // LineageOS's onCreateView, the digits' part: the widget dialpad_view_unthemed.xml's DigitsEditText inflates (its
    // attributes set here), made editable (setCanDigitsBeEdited(true)), then its key listener (UnicodeDialerKeyListener:
    // TextView makes it a filter of the text, so what is typed and what is pasted go through it alike), its click and
    // long click listeners, the TextWatcher, no elegant text height, the as-you-type grouping made off the main thread
    // (onCreate's InitPhoneNumberFormattingTextWatcherWorker, added on success), the cursor hidden; then the number
    // put in by setFormattedDigits, as the model puts a dial intent's.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onCreateView
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#L122-L141
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#beforeTextChanged
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onTextChanged
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#afterTextChanged
    // The XML's background (transparent) never brings the platform EditText's padding, so it is set to none; its
    // textSize and resizing_text_min_size are DigitsEditText's constructor values.
    // not ported: onKey (a hardware keyboard's Enter, point 27: it answers the key's down and its up, and between them
    // the model's call clears the digits while ours keep them as the dialpad slides away: a second call)
    // not ported: configureKeypadListeners, getDeleteButton, dialpadChooser, FloatingActionButtonController (GlassKeypad,
    // the Delete button and GlassCallButton are Compose's), MotorolaUtils (a Motorola carrier's switch off the grouping)
    // not ported: invalidateOptionsMenu, updateMenuOverflowButton (no overflow menu yet: point 18),
    // updateDeleteButtonEnabledState (Delete follows the number), SpecialCharSequenceMgr (afterTextChanged's codes: a
    // code runs only when typed, onKey of Keys below, never from a paste or a link), digitsFilledByIntent (its flag)
    fun onCreateView(context: Context): DigitsEditText {
        val digits = DigitsEditText(context, digitsTextSize, digitsMinTextSize)
        digitsWidget = digits
        // dialpad_view_unthemed.xml's DigitsEditText.
        digits.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        digits.setPadding(0, 0, 0, 0)
        digits.isCursorVisible = false
        digits.isFocusableInTouchMode = true
        digits.freezesText = true
        digits.gravity = Gravity.CENTER
        digits.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        digits.maxLines = 1
        digits.setHorizontallyScrolling(true)
        digits.isSingleLine = true
        digits.textCursorDrawable = null
        digits.minHeight = digitsHeight
        setCanDigitsBeEdited(digits, true)

        digits.keyListener = UnicodeDialerKeyListener.INSTANCE
        digits.setOnClickListener { onClick(DIGITS) }
        digits.setOnLongClickListener { onLongClick(DIGITS) }
        val textWatcher = object : TextWatcher {
            private var wasEmptyBeforeTextChange = false

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                wasEmptyBeforeTextChange = TextUtils.isEmpty(s)
            }

            override fun onTextChanged(input: CharSequence, start: Int, before: Int, changeCount: Int) {
                if (wasEmptyBeforeTextChange != TextUtils.isEmpty(input)) {
                    updateDialpadHint()
                }

                // DTMF Tones do not need to be played here any longer -
                // the DTMF dialer handles that functionality now.
            }

            override fun afterTextChanged(input: Editable) {
                if (isDigitsEmpty()) {
                    digits.isCursorVisible = false
                }

                // Its dialpadQueryListener.onDialpadQueryChanged: the screen's number.
                number = input.toString()
            }
        }
        digits.addTextChangedListener(textWatcher)
        digits.isElegantTextHeight = false

        formatterScope.launch {
            val watcher = withContext(Dispatchers.Default) { InitPhoneNumberFormattingTextWatcherWorker.doInBackground(iso) }
            digits.addTextChangedListener(watcher)
        }

        digits.isCursorVisible = false

        // LineageOS's setFormattedDigits: sets formatted digits to digits field.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#setFormattedDigits
        fun setFormattedDigits(data: String, normalizedNumber: String?) {
            val formatted = getFormattedDigits(data, normalizedNumber, iso)
            if (!TextUtils.isEmpty(formatted)) {
                val editable = digits.text
                editable.replace(0, editable.length, formatted)
                // for some reason this isn't getting called in the digits.replace call above..
                // but in any case, this will make sure the background drawable looks right
                textWatcher.afterTextChanged(editable)
            }
        }
        if (!digitsFilled) {
            setFormattedDigits(number, null)
            digitsFilled = true
        } else {
            // TextView's onRestoreInstanceState for its freezesText: the text set back as it was, the cursor at its
            // end (setText leaves it at the start).
            // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#onRestoreInstanceState
            // not ported: onRestoreInstanceState (TextView's own: the widget has no id to save under, its steps here)
            digits.setText(number)
            digits.setSelection(digits.text.length)
        }
        return digits
    }

    // The digits: the model's DigitsEditText in Compose's AndroidView, as androidx's AndroidViewWithReleaseSample hosts
    // a view: made once by its factory (onCreateView), its theme's look set by update, let go by onRelease. A new
    // number to open with (`initial`) makes a new one, as the model fills its digits from each new intent.
    // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui/samples/src/main/java/androidx/compose/ui/samples/AndroidViewSample.kt#AndroidViewWithReleaseSample
    // not ported: AndroidViewWithReleaseSample, LifecycleAwareView (the sample's own composable and view)
    val field: @Composable () -> Unit = {
        key(initial) {
            AndroidView(
                factory = { context -> onCreateView(context) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter),
                update = { view ->
                    view.setTextColor(digitsTextColor.toArgb())
                    view.typeface = digitsTypeface
                    // updateDialpadHint's digits.setContentDescription(hint), null otherwise.
                    view.contentDescription = digitsContentDescription
                },
                onRelease = { view ->
                    if (digitsWidget === view) digitsWidget = null
                }
            )
        }
    }

    val keys: @Composable () -> Unit = {
        // The network the call would go over, before it is placed; none while a call goes on (its island is at the top).
        val cell: CellWatch = koinInject()
        val sims by cell.sims.collectAsState()
        val inCall = com.yaz.dialer.feature.call.ongoingCall() != null
        Keys(
            field = field,
            protocol = if (inCall) null else sims.firstOrNull { it.isDefaultVoice }?.forCalls?.takeIf { it != Protocol.NONE },
            number = number,
            dialString = dialString,
            lit = lit,
            onKey = { key ->
                onPressed(key, true)
                // As on every phone, a code works the moment it is typed.
                if (key == '#' || key == '*') {
                    if (Dialing.special(context, number)) clearDialpad()
                }
            },
            onKeyUp = { onPressed(null, false) },
            onHeld = { key ->
                // The model's long presses first (1 and 0), then the app's own: the key already went in when it went
                // down; held, it stands for something else in its place.
                onLongClick(key) || when {
                    key == '*' -> {
                        removePreviousDigitIfPossible('*')
                        keyPressed(KeyEvent.KEYCODE_COMMA)
                        true
                    }
                    // Held alone, # plays the Gran Vals on the keys.
                    key == '#' && TextUtils.equals(digitsWidget?.text, "#") && lit == null -> {
                        clearDialpad()
                        eggScope.launch { GranVals.play { lit = it } }
                        true
                    }
                    key == '#' -> {
                        removePreviousDigitIfPossible('#')
                        keyPressed(KeyEvent.KEYCODE_SEMICOLON)
                        true
                    }
                    key in '2'..'9' && TextUtils.equals(digitsWidget?.text, key.toString()) -> {
                        clearDialpad()
                        val digit = key - '0'
                        val target = settings.current.speedDial[digit]
                        if (target != null) place { Dialing.call(context, target) } else assigning = digit
                        true
                    }
                    else -> false
                }
            },
            // The pill pastes as the digits' own toolbar does: TextView's onTextContextMenuItem(android.R.id.paste),
            // the clipboard's text in place of the selection through the key listener.
            onPaste = { digitsWidget?.onTextContextMenuItem(android.R.id.paste) },
            onVoicemail = { voicemail() },
            onSos = { emergency -> place { Dialing.call(context, emergency) } },
            onDelete = { onClick(DELETE_BUTTON) },
            onClear = { onLongClick(DELETE_BUTTON) },
            // No digits: the last number dialled comes back into them; a second press calls it.
            onCall = { onClick(DIAL_BUTTON) }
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
                // its return-to-call bar over the keypad (the user, 2026-10-30). The network a call would go over is
                // the line under the digits (Keys).
                if (com.yaz.dialer.feature.call.ongoingCall() != null) com.yaz.dialer.feature.call.ReturnToCall()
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

    fun handleDialButtonPressed(digits: EditText, call: (String) -> Unit, playTone: () -> Unit) {
        if (digits.length() == 0) { // No number entered.
            // No real call made, so treat it as a click
            handleDialButtonClickWithEmptyDigits(digits, playTone)
        } else {
            val number = digits.text.toString()
            call(number)
        }
    }

    fun handleDialButtonClickWithEmptyDigits(digits: EditText, playTone: () -> Unit) {
        if (lastNumberDialed.isNotEmpty()) {
            // Recall the last number dialed...
            digits.setText(lastNumberDialed)

            // ...and move the cursor to the end of the digits string,
            // so you'll be able to delete digits using the Delete
            // button (just as if you had typed the number manually.)
            digits.setSelection(digits.text.length)
        } else {
            // There's no "last number dialed" or the background query is still running.
            playTone()
        }
    }
}

private const val EMPTY_NUMBER = ""

// The views the model's onClick and onLongClick tell apart by their R.id: GlassKeypad's keys by their character, the
// call button (dialpad_floating_action_button), Delete (deleteButton) and the digits by a character no key holds.
private const val DIAL_BUTTON = '\n'
private const val DELETE_BUTTON = '\b'
private const val DIGITS = '\u0000'

/**
 * DialerKeyListener with Unicode support. Converts any Unicode(e.g. Arabic) characters that represent digits into
 * digits before filtering the results so that we can support pasted digits from Unicode languages. LineageOS Dialer's
 * UnicodeDialerKeyListener (Apache-2.0, The Android Open Source Project), ported as it is: set as the digits' key
 * listener, TextView puts it among the text's filters (its setFilters adds a key listener that is an InputFilter), so
 * the keys, Android's Paste and the Paste pill all go through it, and nothing else filters what is pasted.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/UnicodeDialerKeyListener.java#UnicodeDialerKeyListener
 */
internal class UnicodeDialerKeyListener : DialerKeyListener() {

    override fun filter(source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
        val converted = PhoneNumberUtils.convertKeypadLettersToDigits(
            PhoneNumberUtils.replaceUnicodeDigits(source.toString())
        )
        // PhoneNumberUtils.replaceUnicodeDigits performs a character for character replacement,
        // so we can assume that start and end positions should remain unchanged.
        val result = super.filter(converted, start, end, dest, dstart, dend)
        if (result == null) {
            if (source == converted) {
                // There was no conversion or filtering performed. Just return null according to
                // the behavior of DialerKeyListener.
                return null
            } else {
                // filter returns null if the charsequence is to be returned unchanged/unfiltered.
                // But in this case we do want to return a modified character string (even if
                // none of the characters in the modified string are filtered). So if
                // result == null we return the unfiltered but converted numeric string instead.
                return converted.subSequence(start, end)
            }
        }
        return result
    }

    companion object {
        val INSTANCE = UnicodeDialerKeyListener()
    }
}

/**
 * An extension of Android telephony's PhoneNumberFormattingTextWatcher. This watcher skips formatting Argentina mobile
 * numbers for domestic calls: libphonenumber's AsYouTypeFormatter, which PhoneNumberFormattingTextWatcher depends on,
 * cannot format them. LineageOS Dialer's DialerPhoneNumberFormattingTextWatcher (Apache-2.0), ported as it is: the
 * digits grouped as they are typed, in the text itself.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#DialerPhoneNumberFormattingTextWatcher
 * Its Guava Ascii.toUpperCase is Kotlin's uppercase in the root locale (a country code is ASCII).
 */
internal class DialerPhoneNumberFormattingTextWatcher(private val countryCode: String) :
    PhoneNumberFormattingTextWatcher(countryCode) {

    @Synchronized
    override fun afterTextChanged(s: Editable) {
        // When the country code is NOT "AR", Android telephony's PhoneNumberFormattingTextWatcher can
        // correctly handle the input so we will let it do its job.
        if (countryCode.uppercase(Locale.ROOT) != "AR") {
            super.afterTextChanged(s)
            return
        }

        // When the country code is "AR", PhoneNumberFormattingTextWatcher can also format the input
        // correctly if the number is NOT for a domestic call to a mobile phone.
        val rawNumber = getRawNumber(s)
        val matcher = AR_DOMESTIC_CALL_MOBILE_NUMBER_PATTERN.matcher(rawNumber)
        if (!matcher.matches()) {
            super.afterTextChanged(s)
            return
        }

        // As modifying the input will trigger another call to afterTextChanged(Editable), we must
        // check whether the input's format has already been removed and return if it has
        // been to avoid infinite recursion.
        if (rawNumber.contentEquals(s)) {
            return
        }

        // If we reach this point, the country code must be "AR" and variable "s" represents a number
        // for a domestic call to a mobile phone. "s" is incorrectly formatted by Android telephony's
        // PhoneNumberFormattingTextWatcher so we remove its format by replacing it with the raw
        // number.
        s.replace(0, s.length, rawNumber)

        // Make sure the cursor is at the end of the text.
        Selection.setSelection(s, s.length)

        PhoneNumberUtils.addTtsSpan(s, 0 /* start */, s.length /* endExclusive */)
    }

    companion object {
        private val AR_DOMESTIC_CALL_MOBILE_NUMBER_PATTERN: Pattern

        // This static initialization block builds a pattern for domestic calls to Argentina mobile
        // numbers:
        // (1) Local calls: 15 <local number>
        // (2) Long distance calls: <area code> 15 <local number>
        // See https://en.wikipedia.org/wiki/Telephone_numbers_in_Argentina for detailed explanations.
        init {
            val regex =
                "0?(" +
                    "  (" +
                    "   11|" +
                    "   2(" +
                    "     2(" +
                    "       02?|" +
                    "       [13]|" +
                    "       2[13-79]|" +
                    "       4[1-6]|" +
                    "       5[2457]|" +
                    "       6[124-8]|" +
                    "       7[1-4]|" +
                    "       8[13-6]|" +
                    "       9[1267]" +
                    "     )|" +
                    "     3(" +
                    "       02?|" +
                    "       1[467]|" +
                    "       2[03-6]|" +
                    "       3[13-8]|" +
                    "       [49][2-6]|" +
                    "       5[2-8]|" +
                    "       [67]" +
                    "     )|" +
                    "     4(" +
                    "       7[3-578]|" +
                    "       9" +
                    "     )|" +
                    "     6(" +
                    "       [0136]|" +
                    "       2[24-6]|" +
                    "       4[6-8]?|" +
                    "       5[15-8]" +
                    "     )|" +
                    "     80|" +
                    "     9(" +
                    "       0[1-3]|" +
                    "       [19]|" +
                    "       2\\d|" +
                    "       3[1-6]|" +
                    "       4[02568]?|" +
                    "       5[2-4]|" +
                    "       6[2-46]|" +
                    "       72?|" +
                    "       8[23]?" +
                    "     )" +
                    "   )|" +
                    "   3(" +
                    "     3(" +
                    "       2[79]|" +
                    "       6|" +
                    "       8[2578]" +
                    "     )|" +
                    "     4(" +
                    "       0[0-24-9]|" +
                    "       [12]|" +
                    "       3[5-8]?|" +
                    "       4[24-7]|" +
                    "       5[4-68]?|" +
                    "       6[02-9]|" +
                    "       7[126]|" +
                    "       8[2379]?|" +
                    "       9[1-36-8]" +
                    "     )|" +
                    "     5(" +
                    "       1|" +
                    "       2[1245]|" +
                    "       3[237]?|" +
                    "       4[1-46-9]|" +
                    "       6[2-4]|" +
                    "       7[1-6]|" +
                    "       8[2-5]?" +
                    "     )|" +
                    "     6[24]|" +
                    "     7(" +
                    "       [069]|" +
                    "       1[1568]|" +
                    "       2[15]|" +
                    "       3[145]|" +
                    "       4[13]|" +
                    "       5[14-8]|" +
                    "       7[2-57]|" +
                    "       8[126]" +
                    "     )|" +
                    "     8(" +
                    "       [01]|" +
                    "       2[15-7]|" +
                    "       3[2578]?|" +
                    "       4[13-6]|" +
                    "       5[4-8]?|" +
                    "       6[1-357-9]|" +
                    "       7[36-8]?|" +
                    "       8[5-8]?|" +
                    "       9[124]" +
                    "     )" +
                    "   )" +
                    " )?15" +
                    ").*"
            AR_DOMESTIC_CALL_MOBILE_NUMBER_PATTERN = Pattern.compile(regex.replace(Regex("\\s+"), ""))
        }

        private fun getRawNumber(s: Editable): String {
            val rawNumberBuilder = StringBuilder()

            for (i in 0 until s.length) {
                val c = s[i]
                if (PhoneNumberUtils.isNonSeparator(c)) {
                    rawNumberBuilder.append(c)
                }
            }

            return rawNumberBuilder.toString()
        }
    }
}

// LineageOS's InitPhoneNumberFormattingTextWatcherWorker: the watcher made off the main thread (its constructor loads
// the country's formatting rules), added to the digits once made (onCreateView's coroutine, the model's onSuccess).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#InitPhoneNumberFormattingTextWatcherWorker
private object InitPhoneNumberFormattingTextWatcherWorker {
    fun doInBackground(countryCode: String): DialerPhoneNumberFormattingTextWatcher =
        DialerPhoneNumberFormattingTextWatcher(countryCode)
}

/**
 * Format the provided string of digits into one that represents a properly formatted phone number, retaining any
 * post-dial portion of the string. LineageOS's getFormattedDigits (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#getFormattedDigits
 */
internal fun getFormattedDigits(dialString: String, normalizedNumber: String?, countryIso: String): String {
    var number = PhoneNumberUtils.extractNetworkPortion(dialString).orEmpty()
    // Also retrieve the post dial portion of the provided data, so that the entire dial
    // string can be reconstituted later.
    val postDial = PhoneNumberUtils.extractPostDialPortion(dialString).orEmpty()

    if (TextUtils.isEmpty(number)) {
        return postDial
    }

    number = formatNumber(number, normalizedNumber, countryIso).orEmpty()

    if (TextUtils.isEmpty(postDial)) {
        return number
    }

    return number + postDial
}

// LineageOS's PhoneNumberHelper.formatNumber: Android's PhoneNumberUtils.formatNumber, else the number as it came.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#formatNumber
// not ported: MotorolaUtils (shouldDisablePhoneNumberFormatting, a Motorola carrier's switch off the formatting)
internal fun formatNumber(number: String?, numberE164: String?, countryIso: String): String? {
    // The number can be null e.g. schema is voicemail and uri content is empty.
    if (number == null) {
        return null
    }

    val formattedNumber = PhoneNumberUtils.formatNumber(number, numberE164, countryIso)
    return formattedNumber ?: number
}

// The Paste pill shows while the clipboard holds text, read from its description alone (no clip read, so Android's
// notice that the app pasted never shows for a look), with the MIME types TextView's canPasteAsPlainText reads: plain
// text or HTML. Read again at ON_RESUME, when the window takes the focus (ClipboardService answers only the app in
// focus, clipboardAccessAllowed) and at each change of the clip; the listener goes when the row leaves.
// https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#canPasteAsPlainText
// https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/services/core/java/com/android/server/clipboard/ClipboardService.java#L1317-L1405
// not ported: canPaste (hidden: the pill pastes through the digits' onTextContextMenuItem, which runs it), isStyledText
// (a number is copied as plain text, which the pill takes too)
// not ported: clipboardAccessAllowed (the system's own)
@Composable
private fun rememberTextClip(): Boolean {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    var pasteable by remember { mutableStateOf(canPasteAsPlainText(clipboard)) }
    LifecycleResumeEffect(clipboard) {
        pasteable = canPasteAsPlainText(clipboard)
        onPauseOrDispose {}
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) pasteable = canPasteAsPlainText(clipboard) }
    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { pasteable = canPasteAsPlainText(clipboard) }
        clipboard?.addPrimaryClipChangedListener(listener)
        onDispose { clipboard?.removePrimaryClipChangedListener(listener) }
    }
    return pasteable
}

internal fun canPasteAsPlainText(clipboard: ClipboardManager?): Boolean = runCatching {
    val description: ClipDescription = clipboard?.primaryClipDescription ?: return@runCatching false
    val isPlainType = description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
    isPlainType || description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
}.getOrDefault(false)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Keys(
    field: @Composable () -> Unit,
    protocol: Protocol?,
    number: String,
    dialString: String,
    lit: Char?,
    onKey: (Char) -> Unit,
    onKeyUp: () -> Unit,
    onHeld: (Char) -> Boolean,
    onPaste: () -> Unit,
    onVoicemail: () -> Unit,
    onSos: (String) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onCall: () -> Unit
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 440.dp)) {
        // The number: the whole row is the digits, LineageOS's DigitsEditText across the row as in its dialpad_view.
        field()
        // Under the digits, the network a call would go over, drawn as the call screen draws its line: LineageOS
        // InCallUI's top row (ContactGridTopRow), the Wi-Fi icon and the words inline, the protection's colour only on
        // an old or an unprotected network, in the style of the dialpad's line under the digits (PlaceLine's). Plain
        // text, no zone, no tap. As PlaceLine, it holds one line of its style from the first frame, the network known
        // or not, and its words only fade in and out on the theme's default effects spec: nothing moves on any size.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java#getInfo
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/PlaceLine.kt#PlaceLine
        // not ported: PlaceLine (its place words and night moon are its own; its line held and its fade are here)
        var last by remember { mutableStateOf(protocol) }
        protocol?.let { last = it }
        val style = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
        val shown by animateFloatAsState(if (protocol != null) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "network")
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.heightIn(min = lineHeight).graphicsLayer { alpha = shown }
        ) {
            last?.let { ContactGridTopRow(it, CellProtection.protectionOf(it), style, Modifier.padding(horizontal = PageGutter)) }
        }
        // Under it, a row of its own, never over the digits: before anything is typed Voicemail, Paste while the
        // clipboard holds text, and SOS; then where the number rings, or "Emergency call", the line the released
        // dialpad drew under its digits, moved here as it was. It keeps the height of a pill whatever it shows, so the
        // keys never move.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/66b1e4f/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#L647-L670
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = LocalMinimumInteractiveComponentSize.current)
        ) {
            if (number.isNotEmpty()) {
                // Emergency numbers say so, in red, before they are dialled.
                val emergency = remember(dialString) { isEmergency(context, dialString) }
                // Its words only fade: the number never moves.
                val emergencyAlpha by animateFloatAsState(
                    if (emergency) 1f else 0f,
                    MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "emergency"
                )
                // Where it rings, and the time there when it is not the same.
                if (!emergency) com.yaz.dialer.ui.component.PlaceLine(dialString, known = false, small = true)
                if (emergency || emergencyAlpha > 0f) {
                    Text(
                        "Emergency call",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.graphicsLayer { alpha = emergencyAlpha }
                    )
                }
            } else {
                // Centred, a pill goes under the others when they do not fit (the 200 % font), as the call screen's
                // status row: https://developer.android.com/develop/ui/compose/layouts/flow
                val pasteable = rememberTextClip()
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
