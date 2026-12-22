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
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.view.Menu
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.IntentCompat
import com.yaz.dialer.ui.component.BoldIconButton
import com.yaz.dialer.ui.component.DropdownMenuGroup
import com.yaz.dialer.ui.component.DropdownMenuItem
import com.yaz.dialer.ui.component.GlassMenu
import com.yaz.dialer.ui.component.SelectableDropdownMenuItem
import com.yaz.dialer.feature.recents.CallNote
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.platform.LocalWindowInfo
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
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.resolveAsTypeface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yaz.dialer.R
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.dial.KeyTones
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.core.network.CellProtection
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.ui.component.ContactAvatar
import com.yaz.dialer.ui.component.PageGutter
import com.yaz.dialer.ui.component.ReadableMinSize
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.data.calllog.CallHistory
import com.yaz.dialer.data.contacts.PhoneIndex
import com.yaz.dialer.ui.component.OneHandedMode
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.core.dial.T9Match
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.ui.theme.customColors
import com.yaz.dialer.ui.theme.zone
import com.yaz.dialer.feature.call.GlassCallButton
import com.yaz.dialer.ui.component.TopActionSize
import com.yaz.dialer.ui.component.softBottomEdge
import com.yaz.dialer.ui.component.softTopEdge
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yaz.dialer.navigation.ButtonSize
import com.yaz.dialer.navigation.DialpadButtonFace
import kotlin.coroutines.cancellation.CancellationException
import com.yaz.dialer.ui.component.BoldButton
import com.yaz.dialer.ui.component.GlassKeypad
import com.yaz.dialer.ui.component.QuietButton
import com.yaz.dialer.ui.component.keypadKeySide
import com.yaz.dialer.ui.component.ZoneSurface
import com.yaz.dialer.ui.component.rememberHaptics
import com.yaz.dialer.ui.component.rememberPermissionAsk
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
    // The contacts group asked whole, its denied ones only, as the model's SpeedDialFragment asks them
    // (getPermissionsCurrentlyDenied of allContactsGroupPermissionsUsedInDialer); the read alone decides the matches.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/speeddial/SpeedDialFragment.java#onEmptyViewActionButtonClicked
    // not ported: Assert.checkArgument (platform: the ask shows only while the read is denied), LogUtil.i (platform: no personal data in logs)
    // Refused for good, the dialog says so and opens Android's page for the app, as Contacts and Recents.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
    // not ported: rememberPermissionAsk, openAppSettings (the app's own copy in ui/component, called as it is)
    val askContacts = rememberPermissionAsk(
        getPermissionsCurrentlyDenied(context, allContactsGroupPermissionsUsedInDialer),
        title = "Contacts are off",
        message = "Allow Contacts for Dialer in Android's settings",
        onRefused = { haptics.reject() }
    ) {
        contactsAllowed = hasContactsReadPermissions(context)
        if (contactsAllowed) book.refresh()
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
    // shouldShowEmergencyCallWarning, else no hint (dialpad_view_unthemed.xml's digits_hint is GONE by default and
    // updateDialpadHint sets it GONE) and no description. Its digitsHint gone under typed digits
    // is Suggestions' own (the hint shows only with none typed); the description goes with the first digit, where the
    // model's stays until its next update. Asked off the main thread, the newest ask winning: its getCarrierConfig and
    // getServiceState are binder calls.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#updateDialpadHint
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#digits_hint
    var emergencyCallWarning by remember { mutableStateOf(false) }
    val hintUpdates = remember { MutableStateFlow(0) }
    LaunchedEffect(hintUpdates) {
        hintUpdates.collectLatest {
            emergencyCallWarning = withContext(Dispatchers.IO) { shouldShowEmergencyCallWarning(context) }
        }
    }
    fun updateDialpadHint() = hintUpdates.update { it + 1 }
    val digitsHint = if (emergencyCallWarning) "Emergency calling not available" else null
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
    // The phone book's rows behind the matches (their type, label, lookup key, carrier presence), read off the main
    // thread as the model's SearchContactsCursorLoader loads its cursor, again whenever the phone book changes.
    val searchCursor by produceState(emptyMap<String, SearchCursorRow>(), entries, contactsAllowed) {
        value = if (contactsAllowed) withContext(Dispatchers.IO) { loadInBackground(context) } else emptyMap()
    }

    // Held 2 to 9: the number given to that key, or the choice of one.
    val settings: SettingsStore = koinInject()
    var assigning by remember { mutableStateOf<Int?>(null) }

    // Waiting for the call permission, with the call it was asked for.
    var pendingCall by remember { mutableStateOf<(() -> Boolean)?>(null) }
    // Refused for good, the dialog says so and opens Android's page for the app, as Contacts and Recents.
    // https://github.com/213YaZ786/SMS/blob/main/app/src/main/java/com/yaz/sms/ui/component/PermissionHelp.kt#rememberPermissionAsk
    // not ported: rememberPermissionAsk, openAppSettings (the app's own copy in ui/component, called as it is)
    val askCall = rememberPermissionAsk(
        arrayOf(Manifest.permission.CALL_PHONE),
        title = "Calls are off",
        message = "Allow Phone for Dialer in Android's settings",
        onRefused = {
            pendingCall = null
            haptics.reject()
        }
    ) {
        val placed = pendingCall
        pendingCall = null
        if (placed != null && placed()) onClose()
    }
    fun place(placed: () -> Boolean) {
        if (!Dialing.canCall(context)) {
            pendingCall = placed
            askCall()
            return
        }
        if (placed()) onClose() else haptics.reject()
    }
    // [extras]: the call's extras as CallIntentBuilder's build gives them (the account, the subject, the video state),
    // handed by Dialing.call to Telecom's placeCall as the model's TelecomUtil.placeCall hands its intent's extras.
    fun call(target: String, extras: Bundle = Bundle()) {
        if (T9.clean(target).isEmpty()) {
            haptics.reject()
            return
        }
        if (Dialing.special(context, target)) {
            onClose()
            return
        }
        place { Dialing.call(context, target, extras) }
    }
    fun voicemail() = place { Dialing.voicemail(context) }

    // The easter eggs: what is typed (1876, 76253, 555-01xx), and the key a held # lights.
    var egg by remember { mutableStateOf<DialEgg?>(null) }
    LaunchedEffect(dialString) { eggFor(dialString)?.let { egg = it } }
    var lit by remember { mutableStateOf<Char?>(null) }
    val eggScope = androidx.compose.runtime.rememberCoroutineScope()
    var wide by remember { mutableStateOf(false) }

    // The account the next call from the dialpad goes over, chosen in Call via (onMenuItemClick); none, Telecom's
    // default: the model's selectedAccount.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#L204
    var selectedAccount by remember { mutableStateOf<PhoneAccountHandle?>(null) }

    // LineageOS's clearDialpad: the digits emptied, the account chosen forgotten.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#clearDialpad
    fun clearDialpad() {
        val digits = digitsWidget
        if (digits != null) {
            digits.text.clear()
        }
        selectedAccount = null
    }

    // The dialpad's query as MainSearchController's onDialpadQueryChanged hands it to the search: the digits normalized
    // (normalizeNumber below) as the query, the digits as they are as the raw number; the search's actions for a dialpad
    // search (getActions), each row given the raw number, else the query, as SearchAdapter's onBindViewHolder binds them.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onDialpadQueryChanged
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchAdapter.java#onBindViewHolder
    // not ported: onDialpadQueryChanged, onBindViewHolder (their steps here), process_quote_emergency_unquote (the eggs and codes are Keys' own)
    val rawNumber = number
    val query = normalizeNumber(rawNumber)
    val searchActions = remember(query) { getActions(context, query, CallInitiationType.DIALPAD) }
    val actionQuery = if (TextUtils.isEmpty(rawNumber)) query else rawNumber

    // NewSearchFragment's placeCall: the number called with the video state of the row (CallIntentBuilder's
    // setIsVideoCall), then the dialpad gone as onCallPlacedFromSearch hides it (call's onClose).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#placeCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#placeVoiceCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#placeVideoCall
    // not ported: CallSpecificAppData, setAllowAssistedDial (the model's logging and assisted dialing, point 31)
    fun placeCall(phoneNumber: String, position: Int, isVideoCall: Boolean) {
        call(phoneNumber, CallIntentBuilder().setIsVideoCall(isVideoCall).build())
    }
    val rowClickListener = object : RowClickListener {
        override fun placeVoiceCall(phoneNumber: String, ranking: Int) {
            placeCall(phoneNumber, ranking, false)
        }

        override fun placeVideoCall(phoneNumber: String, ranking: Int) {
            placeCall(phoneNumber, ranking, true)
        }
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

    // LineageOS's onPressed: a key gone down, by its view, typed through keyPressed and added to pressedDialpadKeys; the
    // last key held gone up stops the tone. The view is GlassKeypad's key, by its character; GlassKeypad keeps the keys
    // held and releases only once none is (null here), so the keys held here are all cleared then. onLongClick reads
    // them (0 held by touch).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onPressed
    // not ported: pressedDialpadKeys.remove of one key (in app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#PressedDialpadKeys)
    val pressedDialpadKeys = remember { HashSet<Char>(12) }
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
            if (view != null) pressedDialpadKeys.add(view)
        } else {
            // GlassKeypad's release comes once no key is held.
            pressedDialpadKeys.clear()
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

    // The model's handleDialButtonPressed on the digits widget (LastNumberDialed below), the call built with the account
    // chosen in Call via (CallIntentBuilder's setPhoneAccountHandle(selectedAccount)).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#handleDialButtonPressed
    fun handleDialButtonPressed() {
        val digits = digitsWidget ?: return
        redial.handleDialButtonPressed(
            digits,
            call = { call(it, CallIntentBuilder().setPhoneAccountHandle(selectedAccount).build()) },
            playTone = { haptics.reject() }
        )
    }

    // LineageOS's onKey, the digits' key listener: a hardware keyboard's Enter places the call (handleDialButtonPressed)
    // and is consumed. Android hands the listener the key's down and its up: the call is placed on the down, the up
    // only consumed, since the digits stay while the dialpad slides away (the model's call clears them first).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onKey
    fun onKey(view: View, keyCode: Int, event: KeyEvent): Boolean {
        if (view === digitsWidget) {
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    handleDialButtonPressed()
                }
                return true
            }
        }
        return false
    }

    // LineageOS's onHiddenChanged: the dialpad shown, the digits take the focus, so a hardware keyboard's digits, *, #
    // and + go to the DigitsEditText's onKeyDown, its key listener (UnicodeDialerKeyListener) writing them as the
    // keys' keyPressed does with digits.onKeyDown. Its getView() check is the digits widget's; the dialpad shows each
    // time a digits widget is made (the effect below).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onHiddenChanged
    // not ported: animateShow, onDialpadShown, isDialpadChooserVisible (the dialpad's entrance is Compose's, no listener
    // waits for it, no dialpad chooser)
    fun onHiddenChanged(hidden: Boolean) {
        val digits = digitsWidget ?: return
        if (!hidden) {
            digits.requestFocus()
        }
    }
    LaunchedEffect(digitsWidget) { onHiddenChanged(false) }

    // MainSearchController's dialpad shown or slid down: the dialpad fragment's isDialpadSlideUp, true each time the
    // dialpad opens (a new number to open with included), kept with the screen.
    var isDialpadSlideUp by rememberSaveable(initial) { mutableStateOf(true) }
    val keyboardController = LocalSoftwareKeyboardController.current
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#isDialpadVisible
    fun isDialpadVisible(): Boolean = isDialpadSlideUp

    // MainSearchController's hideDialpad: the dialpad slides down (its pills, keys and call row leave on the scheme's
    // spatial and effects specs, Keys below), the FAB shows (the round dialpad button over the digits), the query stays
    // where the toolbar takes it (transferQueryFromDialpad: the digits' line stays at the bottom, the digits kept).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#hideDialpad
    // not ported: the dialpad fragment null, not added and hidden checks, LogUtil, isSafeToCommitTransactions and the
    // fragment transaction (platform: one composable holds the dialpad), activity.setTitle (platform: the window title
    // is never shown), the animate flag (platform: the slide always plays, as the model's callers ask)
    // not ported: AnimationListener, onAnimationStart, onAnimationEnd, onAnimationRepeat (platform: AnimatedVisibility
    // removes the keys at its exit's end)
    fun hideDialpad() {
        if (!isDialpadSlideUp) {
            // Dialpad fragment is already slide down.
            return
        }

        isDialpadSlideUp = false
    }

    // MainSearchController's showDialpad: the FAB hidden, the dialpad slid up again over the same digits, which take the
    // focus as its transaction.show(dialpadFragment) makes DialpadFragment's onHiddenChanged(false) ask.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#showDialpad
    // not ported: the search fragment's creation and setQuery, setStartedFromNewIntent, toolbar.expand,
    // notifyListenersOnSearchOpen, activity.setTitle (platform: the screen and its digits already exist here)
    fun showDialpad() {
        if (isDialpadVisible()) {
            // Dialpad is already visible.
            return
        }

        isDialpadSlideUp = true
        onHiddenChanged(false)
    }

    // MainSearchController's closeSearch is the dialpad closed (onClose, DialerApp's closeDialpad); its closeKeyboard the
    // soft keyboard hidden.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#closeSearch
    // not ported: closeSearch's own steps (in app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#closeDialpad)
    fun closeSearch() = onClose()
    fun closeKeyboard() {
        keyboardController?.hide()
    }

    // MainSearchController's onSearchListTouch, sent by NewSearchFragment's onTouch on each touch down on the list:
    // the dialpad shown with no digits closes the search, with digits it slides down; the dialpad slid down (the
    // regular search's place) with no digits closes the search, with digits hides the keyboard.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onSearchListTouch
    fun onSearchListTouch() {
        if (isDialpadVisible()) {
            if (TextUtils.isEmpty(number)) {
                closeSearch()
            } else {
                hideDialpad()
            }
        } else {
            if (TextUtils.isEmpty(number)) {
                closeSearch()
            } else {
                closeKeyboard()
            }
        }
    }

    // MainSearchController's onBackPressed: the dialpad visible with digits slides down and keeps them. Its other
    // branch, the search visible, is DialerApp's handler (closeDialpad); this one is declared inside the dialpad, after
    // it, so it is asked first, and only while the dialpad shows with digits.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onBackPressed
    // not ported: the search visible branch (in app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#MainTabs)
    PredictiveBackHandler(enabled = isDialpadVisible() && !TextUtils.isEmpty(number)) { events ->
        try {
            events.collect { }
            hideDialpad()
        } catch (cancelled: CancellationException) {
            throw cancelled
        }
    }

    // The matches, moved here as they were so the list's touch reaches onSearchListTouch above.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#L389-L406
    val suggestions: @Composable (Modifier) -> Unit = { modifier ->
        val shownEgg = egg
        if (shownEgg == DialEgg.SNAKE) EggStage(shownEgg, onDone = { egg = null; clearDialpad() })
        if (shownEgg != null && shownEgg != DialEgg.SNAKE) EggStage(shownEgg, onDone = { egg = null }, modifier = modifier)
        else Suggestions(
            typed = number,
            digitsHint = digitsHint,
            wide = wide,
            matches = matches,
            searchCursor = searchCursor,
            searchActions = searchActions,
            actionQuery = actionQuery,
            rowClickListener = rowClickListener,
            contactsAllowed = contactsAllowed,
            onAllowContacts = {
                val deniedPermissions = getPermissionsCurrentlyDenied(context, allContactsGroupPermissionsUsedInDialer)
                if (deniedPermissions.isNotEmpty()) askContacts()
            },
            onSearchListTouch = { onSearchListTouch() },
            modifier = modifier
        )
    }

    // The overflow's menu (buildOptionsMenu below), built once as the model builds it when the dialpad shows; shown
    // by the kit's GlassMenu anchored on its button (points 95, 168).
    val overflowPopupMenu = remember { buildOptionsMenu() }
    var overflowExpanded by rememberSaveable { mutableStateOf(false) }
    // The note's dialog, started with its arguments (CallSubjectDialog.start), shown while they are set.
    var callSubjectDialog by remember { mutableStateOf<Bundle?>(null) }

    // LineageOS's onPause: the menu dismissed when the dialpad leaves the screen.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onPause
    // not ported: onPause (its tone, last number and codes steps are the resume effects above and KeyTones')
    LifecycleResumeEffect(overflowPopupMenu) {
        onPauseOrDispose { overflowExpanded = false }
    }

    // LineageOS's onClick: the call button calls (handleDialButtonPressed, after its haptic), Delete takes the digit
    // before the cursor (keyPressed(KEYCODE_DEL)), a tap on the digits shows the cursor once there are digits, the
    // overflow shows its menu. The view by its id, R.id.*: DIAL_BUTTON, DELETE_BUTTON, DIGITS and DIALPAD_OVERFLOW below.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onClick
    // Its performHapticFeedback(VIRTUAL_KEY) is the app's haptics.tick().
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
        } else if (resId == DIALPAD_OVERFLOW) {
            overflowPopupMenu.show(context, isDigitsEmpty(), selectedAccount)
            // The button already ticked (BoldIconButton): the menu opens with no second haptic.
            overflowExpanded = true
        }
    }

    // LineageOS's onMenuItemClick: an account of Call via becomes the selected account; Add 2-sec pause and Add wait
    // put their character in the digits (updateDialString below); Call with a note starts the note's dialog with the
    // digits, its hideAndClearDialpad done once the dialog finishes (the dialog is drawn in the dialpad).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onMenuItemClick
    fun onMenuItemClick(item: OptionsMenuItem): Boolean {
        if (item.groupId == Menu.FIRST) {
            val intent = checkNotNull(item.intent)
            selectedAccount = IntentCompat.getParcelableExtra(
                intent, TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, PhoneAccountHandle::class.java
            )
            return true
        }
        val digits = digitsWidget ?: return false
        val resId = item.itemId
        if (resId == MENU_2S_PAUSE) {
            updateDialString(digits, PAUSE)
            return true
        } else if (resId == MENU_ADD_WAIT) {
            updateDialString(digits, WAIT)
            return true
        } else if (resId == MENU_CALL_WITH_NOTE) {
            callSubjectDialog = CallSubjectDialog.start(digits.text.toString())
            return true
        } else {
            return false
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
    // Its 0 takes out the 0s only while the key is held by touch (pressedDialpadKeys.contains), not for TalkBack's long
    // click, which types nothing first.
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
            if (pressedDialpadKeys.contains(view)) {
                // If the zero key is currently pressed, then the long press occurred by touch
                // (and not via other means like certain accessibility input methods).
                // Remove the '0' that was input when the key was first pressed.
                removePreviousDigitIfPossible('0')
                removePreviousDigitIfPossible('0')
            }
            keyPressed(KeyEvent.KEYCODE_PLUS)
            tones.stop()
            pressedDialpadKeys.remove(view)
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
    // not ported: deleteButton, overflowMenuButton (their visibility: Keys' Delete shows with digits, the overflow
    // follows them, updateMenuOverflowButton below)
    fun setCanDigitsBeEdited(digits: EditText, canBeEdited: Boolean) {
        digits.isClickable = canBeEdited
        digits.isLongClickable = canBeEdited
        digits.isFocusableInTouchMode = canBeEdited
        digits.isCursorVisible = false
    }

    // LineageOS's updateMenuOverflowButton: the overflow fades in with the first digit and out with the last, then
    // stays INVISIBLE in its place, so the row never moves; shown at first only with digits (onResume's
    // isDigitsEmpty() ? INVISIBLE : VISIBLE). AnimUtils' fadeIn and fadeOut, DEFAULT_DURATION the platform's own, are
    // the overflow's alpha on the theme's default effects spec (the field below).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#updateMenuOverflowButton
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/animation/AnimUtils.java#L40-L118
    // not ported: fadeIn, fadeOut, onAnimationStart, onAnimationEnd, onAnimationCancel, AnimationCallback, AnimatorListenerAdapter (ViewPropertyAnimator's: animateFloatAsState draws the fade)
    var overflowMenuButtonVisible by remember { mutableStateOf(number.isNotEmpty()) }
    fun updateMenuOverflowButton(transitionIn: Boolean) {
        overflowMenuButtonVisible = transitionIn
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
    // not ported: configureKeypadListeners, getDeleteButton, dialpadChooser, FloatingActionButtonController (GlassKeypad,
    // the Delete button and GlassCallButton are Compose's), MotorolaUtils (a Motorola carrier's switch off the grouping)
    // not ported: invalidateOptionsMenu (the activity's own menu: the dialpad's is the overflow's, built at each show),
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
        digits.setOnKeyListener { view, keyCode, event -> onKey(view, keyCode, event) }
        digits.setOnLongClickListener { onLongClick(DIGITS) }
        val textWatcher = object : TextWatcher {
            private var wasEmptyBeforeTextChange = false

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                wasEmptyBeforeTextChange = TextUtils.isEmpty(s)
            }

            override fun onTextChanged(input: CharSequence, start: Int, before: Int, changeCount: Int) {
                if (wasEmptyBeforeTextChange != TextUtils.isEmpty(input)) {
                    updateMenuOverflowButton(wasEmptyBeforeTextChange)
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
                // The model shows its contacts list with the keys down, never an empty screen; we have no list for an
                // empty number, so the keys slide back up on showDialpad (the FAB's own call).
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#showDialpad
                if (number.isEmpty()) showDialpad()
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
    // The digits' row as dialpad_view_unthemed.xml lays it: the overflow (dialpad_overflow, More vert, "More options")
    // at its start, the digits across the rest; the model's Delete at its end is under the keys here (Keys), its room
    // kept, so the digits stay centred as the model's sit between its two buttons. The overflow's fade
    // (updateMenuOverflowButton): faded out, it is neither drawn nor tapped, its place kept (INVISIBLE). Its menu is
    // composed beside it (DialpadOptionsMenu), the button the item it lifts.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#L94-L155
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/values/strings.xml#description_dialpad_overflow
    // The fade as the digits' emergency line fades (its alpha on the effects spec, drawn while above 0), the button the
    // kit's icon button as the app's other round icon buttons:
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#L640-L672
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/BoldButtons.kt#BoldIconButton
    // not ported: BoldIconButton (the kit's, called as it is)
    val overflowAlpha by animateFloatAsState(
        if (overflowMenuButtonVisible) 1f else 0f,
        MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "overflow"
    )
    val field: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().padding(horizontal = PageGutter), contentAlignment = Alignment.Center) {
            key(initial) {
                AndroidView(
                    factory = { context -> onCreateView(context) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = LocalMinimumInteractiveComponentSize.current),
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
            // The one-handed side as FlorisBoard's ImeUi reads it: the overflow button at the field's start for END (a
            // right hand, as today), at its end for START (Settings' Left-handed), the row mirrored.
            // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
            // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
            // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
            val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
            // The menu belongs to its button, as the model's new PopupMenu(getActivity(), invoker): the kit's tracker on
            // the button's box, the menu's anchor: it opens under the button, which never moves (point 168).
            Box(Modifier.align(if (oneHandedMode == OneHandedMode.START) Alignment.CenterEnd else Alignment.CenterStart)) {
                if (overflowAlpha > 0f) {
                    BoldIconButton(
                        onClick = { onClick(DIALPAD_OVERFLOW) },
                        enabled = overflowMenuButtonVisible,
                        modifier = Modifier.graphicsLayer { alpha = overflowAlpha }
                    ) {
                        Icon(AppIcons.MoreVert, contentDescription = "More options")
                    }
                }
                DialpadOptionsMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false },
                    popupMenu = overflowPopupMenu,
                    onMenuItemClick = { onMenuItemClick(it) }
                )
            }
            // The dialpad slid down, the digits' line keeps its Delete at the end the room was kept for, as
            // dialpad_view_unthemed.xml lays its deleteButton after the digits; a tap takes a digit, held it clears.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#L94-L155
            if (!isDialpadSlideUp) {
                Box(Modifier.align(if (oneHandedMode == OneHandedMode.START) Alignment.CenterStart else Alignment.CenterEnd)) {
                    Backspace(number, LocalMinimumInteractiveComponentSize.current, { onClick(DELETE_BUTTON) }, { onLongClick(DELETE_BUTTON) })
                }
            }
        }
    }

    val keys: @Composable () -> Unit = {
        Keys(
            field = field,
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
                // down; held, it stands for something else in its place. A pause and a wait go in through the
                // overflow's menu, as the model's (its onLongClick holds no * or #).
                onLongClick(key) || when {
                    // Held alone, # plays the Gran Vals on the keys.
                    key == '#' && TextUtils.equals(digitsWidget?.text, "#") && lit == null -> {
                        clearDialpad()
                        eggScope.launch { GranVals.play { lit = it } }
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
            onVoicemail = { voicemail() },
            onSos = { emergency -> place { Dialing.call(context, emergency) } },
            onDelete = { onClick(DELETE_BUTTON) },
            onClear = { onLongClick(DELETE_BUTTON) },
            // No digits: the last number dialled comes back into them; a second press calls it.
            onCall = { onClick(DIAL_BUTTON) },
            isDialpadSlideUp = isDialpadSlideUp,
            onShowDialpad = { showDialpad() },
            wide = wide
        )
    }

    // The side by side layout whenever the window is wider than tall, as the model takes layout-land's
    // dialpad_fragment.xml in landscape: the results on 4 parts, the dialpad on 6.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout-land/dialpad_fragment.xml#L17-L84
    BoxWithConstraints(Modifier.fillMaxSize()) {
        wide = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            // The model's results are match_parent under its top (fragment_search.xml's RecyclerView): with no call they
            // start right under the status bar. A call going on (Add call): its island alone in the middle of a row of a
            // round action's height, as Google's Phone app shows only its return-to-call bar over the keypad (the user,
            // 2026-10-30); the row is laid only then.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/layout/fragment_search.xml#RecyclerView
            // not ported: EmptyContentView (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Suggestions)
            if (com.yaz.dialer.feature.call.ongoingCall() != null) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TopActionSize + 16.dp).padding(horizontal = PageGutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.yaz.dialer.feature.call.ReturnToCall()
                }
            }
            // Calls would go over 2G: the call screen's one notice, in the page's flow under the top (what follows moves
            // down, nothing is covered); none while a call goes on (its island says it).
            val cell: CellWatch = koinInject()
            val sims by cell.sims.collectAsState()
            val twoG = com.yaz.dialer.feature.call.ongoingCall() == null &&
                sims.firstOrNull { it.isDefaultVoice }?.forCalls?.let(CellProtection::protectionOf) == com.yaz.dialer.core.network.Protection.UNPROTECTED
            if (twoG) com.yaz.dialer.feature.call.Alert("2G, calls can be listened to")
            // What scrolls up under the top fades out, never a hard clip: the list's own soft edge (Suggestions).
            if (wide) {
                // The wide row as FlorisBoard's ImeUi row: the keypad laid after the matches for END (a right hand) and
                // before them for START (Settings' Left-handed), each keeping its own layout.
                // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
                // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (both halves keep their
                // weight), the portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                // layout-land/dialpad_fragment.xml's LinearLayout: the spacer of weight 4 (the results), the dialpad's
                // RelativeLayout of weight 6; the app's own wide row before it, its halves weighed so.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout-land/dialpad_fragment.xml#L17-L84
                // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#L892-L930
                // not ported: the shadow View (platform: no shadow, a gap of 32 dp), dialpadChooser (platform: a call
                // shows its island instead), softTopEdge and menuPane (in
                // app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Suggestions)
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageGutter), verticalAlignment = Alignment.CenterVertically) {
                    // The dialpad slid down leaves its digits at the bottom, where the phone's stay.
                    val keypad: @Composable () -> Unit = {
                        Box(
                            Modifier.weight(6f).fillMaxHeight(),
                            contentAlignment = if (isDialpadSlideUp) Alignment.Center else Alignment.BottomCenter
                        ) { keys() }
                    }
                    if (oneHandedMode == OneHandedMode.START) {
                        keypad()
                        Spacer(Modifier.width(32.dp))
                    }
                    // The results on the spacer's 4 parts, the row under the digits at their foot (the dialpad's column
                    // keeps its height for the keys), sliding away with the keys as it did under the digits.
                    Column(Modifier.weight(4f).fillMaxHeight()) {
                        suggestions(Modifier.weight(1f).fillMaxWidth())
                        AnimatedVisibility(
                            visible = isDialpadSlideUp,
                            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
                        ) {
                            DialpadPills(
                                number = number,
                                dialString = dialString,
                                onVoicemail = { voicemail() },
                                onSos = { emergency -> place { Dialing.call(context, emergency) } }
                            )
                        }
                    }
                    if (oneHandedMode == OneHandedMode.END) {
                        Spacer(Modifier.width(32.dp))
                        keypad()
                    }
                }
            } else {
                suggestions(Modifier.weight(1f).fillMaxWidth().padding(horizontal = PageGutter))
                // The keys take what the window leaves once the matches keep one row (SearchContactViewHolder's: its
                // padding of 12 dp above and below around the 44 dp face or its two lines, in the list's padding of 8 dp)
                // and the bottom's gap and navigation bar are laid: the keys then fill that room (DialpadKeys), as
                // dialpad.xml's rows of weight 1 fill the dialpad the fragment gives them.
                // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad.xml#dialpad
                val typography = MaterialTheme.typography
                val density = LocalDensity.current
                val matchRow = 8.dp * 2 + 12.dp * 2 + with(density) { maxOf(44.dp, typography.titleMedium.lineHeight.toDp() + typography.bodyMedium.lineHeight.toDp()) }
                val bottom = 16.dp + with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
                BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.heightIn(max = (maxHeight - matchRow - bottom).coerceAtLeast(0.dp))) { keys() }
                }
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
            onDismiss = { assigning = null },
            // Each number's type as the matches name it: the phone book's row read for them (searchCursor), getLabel.
            label = { entry -> searchCursor["${entry.contactId}/${entry.digits}"]?.let { getLabel(context.resources, it.phoneType, it.phoneLabel) }.orEmpty() }
        )
    }

    // The note's dialog, started by onMenuItemClick. Its Send & call places the call as mSendAndCallOnClickListener
    // does (CallIntentBuilder with the dialog's account and subject, through call's place); its finish is then
    // onMenuItemClick's hideAndClearDialpad (onCallPlacedFromDialpad: the dialpad gone, onClose), unless the call
    // waits for the call permission, whose answer closes it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#L139-L151
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#hideAndClearDialpad
    // not ported: hideAndClearDialpad (onClose is its onCallPlacedFromDialpad)
    callSubjectDialog?.let { arguments ->
        CallSubjectDialog(
            arguments = arguments,
            finish = {
                callSubjectDialog = null
                if (pendingCall == null) onClose()
            },
            placeCall = { number, phoneAccountHandle, subject ->
                call(number, CallIntentBuilder().setPhoneAccountHandle(phoneAccountHandle).setCallSubject(subject).build())
            }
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
// call button (dialpad_floating_action_button), Delete (deleteButton), the digits and the overflow (dialpad_overflow)
// by a character no key holds.
private const val DIAL_BUTTON = '\n'
private const val DELETE_BUTTON = '\b'
private const val DIGITS = '\u0000'
private const val DIALPAD_OVERFLOW = '\u0001'

/**
 * DialerKeyListener with Unicode support. Converts any Unicode(e.g. Arabic) characters that represent digits into
 * digits before filtering the results so that we can support pasted digits from Unicode languages. LineageOS Dialer's
 * UnicodeDialerKeyListener (Apache-2.0, The Android Open Source Project), ported as it is: set as the digits' key
 * listener, TextView puts it among the text's filters (its setFilters adds a key listener that is an InputFilter), so
 * the keys and Android's Paste both go through it, and nothing else filters what is pasted.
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

// LineageOS's ADD_CALL_MODE_KEY: the extra the in-call screen's "Add call" sets on its dial intent.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#L134
private const val ADD_CALL_MODE_KEY = "add_call_mode"

/**
 * Determines whether an add call operation is requested. LineageOS's isAddCallMode (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#isAddCallMode
 */
internal fun isAddCallMode(intent: Intent?): Boolean {
    if (intent == null) {
        return false
    }
    val action = intent.action
    if (Intent.ACTION_DIAL == action || Intent.ACTION_VIEW == action) {
        // see if we are "adding a call" from the InCallScreen; false by default.
        return intent.getBooleanExtra(ADD_CALL_MODE_KEY, false)
    } else {
        return false
    }
}

/**
 * The digits a dial intent fills the dialpad with, null when it fills none. LineageOS's fillDigitsIfNecessary
 * (Apache-2.0): a tel: number with its Unicode digits and keypad letters made digits; a contact's number (the data
 * row of a person or a phone, Android's old contacts types) queried from the intent's URI, with the contacts'
 * permission only. The model fills only from a new intent (firstLaunch, startedFromNewIntent): MainActivity calls
 * this for a new intent alone. Called off the main thread: the URI is another app's, the query outside data.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#fillDigitsIfNecessary
 * not ported: digitsFilledByIntent (the model's flag, read by nothing it keeps), setFormattedDigits (the dialpad puts
 * the digits in itself, DialpadScreen's onCreateView, from the number DialRequests carries: the digits alone, so the
 * query's NUMBER_KEY, the model's normalizedNumber, stays out)
 * A provider that refuses the query or lacks its columns fills nothing, as a null cursor: the intent is another
 * app's, and a dial intent only ever fills the dialpad.
 */
@Suppress("DEPRECATION")
internal fun fillDigitsIfNecessary(context: Context, intent: Intent): String? {
    val action = intent.action
    if (Intent.ACTION_DIAL == action || Intent.ACTION_VIEW == action) {
        val uri = intent.data
        if (uri != null) {
            if (PhoneAccount.SCHEME_TEL == uri.scheme) {
                // Put the requested number into the input area
                val data = uri.schemeSpecificPart
                val converted = PhoneNumberUtils.convertKeypadLettersToDigits(
                    PhoneNumberUtils.replaceUnicodeDigits(data)
                )
                return converted
            } else {
                if (!hasContactsReadPermissions(context)) {
                    return null
                }
                val type = intent.type
                if (android.provider.Contacts.People.CONTENT_ITEM_TYPE == type ||
                    android.provider.Contacts.Phones.CONTENT_ITEM_TYPE == type
                ) {
                    // Query the phone number
                    val c = try {
                        context.contentResolver.query(
                            uri,
                            arrayOf(
                                android.provider.Contacts.PhonesColumns.NUMBER,
                                android.provider.Contacts.PhonesColumns.NUMBER_KEY
                            ),
                            null,
                            null,
                            null
                        )
                    } catch (e: RuntimeException) {
                        null
                    }
                    if (c != null) {
                        c.use {
                            if (runCatching { c.moveToFirst() }.getOrDefault(false)) {
                                // Put the number into the input area
                                return runCatching { c.getString(0) }.getOrNull()
                            }
                        }
                    }
                }
            }
        }
    }
    return null
}

/**
 * The digits a new intent opens the dialpad with. LineageOS's configureScreenFromIntent (Apache-2.0): "Add call"
 * shows the dialpad as it is, else the intent fills the digits when it holds a number.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#configureScreenFromIntent
 * not ported: isLayoutReady (the dialpad takes the number whenever it shows, through DialRequests), showDialpadChooser,
 * isPhoneInUse, setStartedFromNewIntent (the model's "return to call" chooser: while a call goes on the dialpad shows
 * the call island in its middle, the way back to the call)
 */
internal fun configureScreenFromIntent(context: Context, intent: Intent): String {
    // If "Add call" was selected, show the dialpad instead of the dialpad chooser prompt
    if (isAddCallMode(intent)) {
        return EMPTY_NUMBER
    }

    // Don't show the chooser when called via onNewIntent() and phone number is present.
    // i.e. User clicks a telephone link from gmail for example.
    // In this case, we want to show the dialpad with the phone number.
    val digitsFilled = fillDigitsIfNecessary(context, intent)
    return digitsFilled ?: EMPTY_NUMBER
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Keys(
    field: @Composable () -> Unit,
    number: String,
    dialString: String,
    lit: Char?,
    onKey: (Char) -> Unit,
    onKeyUp: () -> Unit,
    onHeld: (Char) -> Boolean,
    onVoicemail: () -> Unit,
    onSos: (String) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onCall: () -> Unit,
    isDialpadSlideUp: Boolean = true,
    onShowDialpad: () -> Unit = {},
    wide: Boolean = false
) {
    val motion = MaterialTheme.motionScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 440.dp)) {
        // The dialpad slid down (MainSearchController's hideDialpad): its fab.show(), the main screen's round dialpad
        // button over the digits at the hand's side, a tap its showDialpad; it leaves as the dialpad slides up again.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#hideDialpad
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#MovableDialpadButton
        // not ported: MovableDialpadButton's move and saved place (platform: its place belongs to the main screen)
        // not ported: hideDialpad, AnimationListener, onAnimationStart, onAnimationEnd, onAnimationRepeat (in
        // app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#hideDialpad)
        AnimatedVisibility(
            visible = !isDialpadSlideUp,
            enter = scaleIn(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = scaleOut(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
        ) {
            val haptics = rememberHaptics()
            Box(
                Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 8.dp),
                contentAlignment = if (LocalLeftHanded.current) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                DialpadButtonFace(
                    base = Modifier.size(ButtonSize).clip(CircleShape),
                    input = Modifier
                        .semantics { contentDescription = "Dialpad" }
                        .clickable(role = Role.Button) {
                            haptics.firm()
                            onShowDialpad()
                        }
                )
            }
        }
        // The number: the whole row is the digits, LineageOS's DigitsEditText across the row as in its dialpad_view.
        field()
        // Under the digits, the dialpad itself: it slides down and leaves (hideDialpad's dialpadFragment.slideDown) and
        // slides back up (showDialpad), the list above taking its height as it goes, as DialerApp slides the dialpad in
        // on the scheme's spatial spec, faded on its effects spec.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/navigation/DialerApp.kt#L729-L733
        AnimatedVisibility(
            visible = isDialpadSlideUp,
            enter = slideInVertically(motion.defaultSpatialSpec()) { it } +
                expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) +
                fadeIn(motion.defaultEffectsSpec()),
            exit = slideOutVertically(motion.defaultSpatialSpec()) { it } +
                shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Top) +
                fadeOut(motion.defaultEffectsSpec())
        ) {
            DialpadKeys(
                number = number,
                dialString = dialString,
                lit = lit,
                onKey = onKey,
                onKeyUp = onKeyUp,
                onHeld = onHeld,
                onVoicemail = onVoicemail,
                onSos = onSos,
                onDelete = onDelete,
                onClear = onClear,
                onCall = onCall,
                wide = wide
            )
        }
    }
}

/**
 * The dialpad under the digits: the pills, the twelve keys and the call row, Keys' own as they were, apart so they
 * slide down and up together (hideDialpad, showDialpad).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Keys
 * not ported: Keys (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Keys)
 *
 * The keys fill the room they are given, as dialpad.xml's four rows of weight 1 share the dialpad's height and its keys
 * of weight 15 its width: a key's side is the smaller of the width's share (three keys and their two gaps) and the
 * height's (four rows and their three gaps, the call row, its gap and the call's label), never over today's side
 * (keypadKeySide) nor under Material's 48 dp touch target; GlassKeypad takes it as its maxSide, and the call row's
 * gaps and buttons follow it in the same ratio. On a wide window ([wide]) the row under the digits is drawn under the
 * matches (DialpadPills, DialpadScreen's wide row) and the call button shows its icon alone, as
 * layout-land/dialpad_fragment.xml's dialpad_floating_action_button has only its contentDescription.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad.xml#dialpad
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout-land/dialpad_fragment.xml#L17-L84
 * not ported: DialpadSpaceStyle (platform: the keys stay centred in their column), dialpadChooser (platform: no
 * chooser list, a call shows its island), the floating action button's margin Space (in
 * app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#DialpadScreen)
 */
@Composable
private fun DialpadKeys(
    number: String,
    dialString: String,
    lit: Char?,
    onKey: (Char) -> Unit,
    onKeyUp: () -> Unit,
    onHeld: (Char) -> Boolean,
    onVoicemail: () -> Unit,
    onSos: (String) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onCall: () -> Unit,
    wide: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (!wide) {
            DialpadPills(number = number, dialString = dialString, onVoicemail = onVoicemail, onSos = onSos)
            Spacer(Modifier.height(16.dp))
        }
        // The keys' natural side, and the call's label under its button (GlassCallButton: 8 dp, then labelMedium).
        val keySide = keypadKeySide()
        val callLabel = if (wide) 0.dp else 8.dp + with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
        BoxWithConstraints(contentAlignment = Alignment.TopCenter) {
            // Three keys and two gaps of 22 dp across; four rows, three gaps of 12 dp, the call row's gap of 20 dp and
            // the call row down, every gap in the key's ratio.
            val widthShare = maxWidth / (3f + 44f / keySide.value)
            val heightShare = (maxHeight - callLabel) / (5f + 56f / keySide.value)
            val side = minOf(keySide, widthShare, heightShare).coerceAtLeast(48.dp)
            val keyFill = side / keySide
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlassKeypad(
                    onPress = onKey,
                    onRelease = onKeyUp,
                    onLongPress = onHeld,
                    voicemail = true,
                    lit = lit,
                    maxSide = side
                )
                Spacer(Modifier.height(20.dp * keyFill))
                // The call row as FlorisBoard's ImeUi row: the one-handed side read from the settings, the backspace
                // laid after the call button for END (a right hand) and before it for START (Settings' Left-handed), the
                // empty column on the other side; each keeps its own layout. It keeps the keys' columns.
                // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
                // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (the keys keep their columns),
                // the portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
                val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(22.dp * keyFill)
                ) {
                    if (oneHandedMode == OneHandedMode.END) Spacer(Modifier.size(side)) else Backspace(number, side, onDelete, onClear)
                    // No halo around it, as the call screen's buttons: the glass lives inside its shape.
                    GlassCallButton(
                        icon = AppIcons.Call,
                        label = "Call",
                        color = customColors().answerFill.accent,
                        contentColor = customColors().answerFill.onAccent,
                        size = side,
                        labelShown = !wide,
                        onClick = onCall
                    )
                    if (oneHandedMode == OneHandedMode.END) Backspace(number, side, onDelete, onClear) else Spacer(Modifier.size(side))
                }
            }
        }
    }
}

/**
 * The row under the digits, moved out of DialpadKeys as it was so a wide window draws it under the matches: with no
 * digits Voicemail and SOS, else where the number rings or "Emergency call". It keeps the height of a pill whatever it
 * shows. The model has no Paste on its dialpad: its digits (dialpad_view_unthemed.xml's DigitsEditText, ours through
 * AndroidView) paste through Android's own long press, so no pill comes or goes beside Voicemail and SOS. The two stay
 * side by side on one line at every font, each given half the row at most, their words shrinking (Compose's
 * TextAutoSize.StepBased) down to the suite's 14 sp floor before anything would wrap.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Keys
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#digits
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
 * not ported: Keys (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#Keys), StepBased (Compose's
 * own, called as it is)
 */
@Composable
private fun DialpadPills(number: String, dialString: String, onVoicemail: () -> Unit, onSos: (String) -> Unit) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // As the model's DialpadView: the digits' row, then straight what lies under it, no line of the network a call
        // would go over (the call screen says its network and warns on 2G; the 2G notice stays at the dialpad's top).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#DialpadView
        // not ported: rate_container and its ild_country and ild_rate (call rates, never shown by the model either),
        // dialpad_back and dialpad_overflow (the dialpad's top row has its own), digits_hint, the delete button and
        // the Dialpad include (the keys below and the call row are the app's own)
        // Under the digits, a row of its own, never over the digits: before anything is typed Voicemail and SOS; then
        // where the number rings, or "Emergency call", the line the released dialpad drew under its digits, moved here
        // as it was. It keeps the height of a pill whatever it shows, so the keys never move.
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
                // Centred, side by side, never wrapping. SOS keeps its whole words (an emergency's countdown is never
                // cut) and is laid first; Voicemail takes the rest, its word shrinking down to the 14 sp floor, and
                // when even that does not fit (the 200 % font on a phone) it shows its icon alone, its name kept for
                // TalkBack, as an icon button: no word is cut and no pill goes under the other.
                // Each icon and its gap as Material sizes them for the button's height (a QuietButton is a text button
                // of ButtonDefaults.MinHeight).
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt#iconSizeFor
                val iconSize = ButtonDefaults.iconSizeFor(ButtonDefaults.MinHeight)
                val iconSpacing = ButtonDefaults.iconSpacingFor(ButtonDefaults.MinHeight)
                // A text button's words in labelLarge (TextButton's ProvideContentColorTextStyle).
                val labelSize = MaterialTheme.typography.labelLarge.fontSize
                // TextLayoutResult.hasVisualOverflow at the smallest size StepBased may take: the word does not fit.
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/commonMain/kotlin/androidx/compose/ui/text/TextLayoutResult.kt#hasVisualOverflow
                var voicemailFits by remember(LocalDensity.current, LocalWindowInfo.current.containerSize) { mutableStateOf(true) }
                Row(
                    modifier = Modifier.padding(horizontal = PageGutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuietButton(
                        onClick = {
                            haptics.tick()
                            onVoicemail()
                        },
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Icon(
                            AppIcons.Voicemail,
                            contentDescription = if (voicemailFits) null else "Voicemail",
                            modifier = Modifier.size(iconSize)
                        )
                        if (voicemailFits) {
                            Spacer(Modifier.width(iconSpacing))
                            Text(
                                "Voicemail",
                                maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false),
                                autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = labelSize),
                                onTextLayout = { if (it.hasVisualOverflow) voicemailFits = false }
                            )
                        }
                    }
                    SosButton(onCall = onSos)
                }
            }
        }
    }
}

/**
 * The call row's backspace: a tap takes the last digit, held it clears the number; an empty number keeps its column
 * empty. Moved out of the call row as it was, so the row can lay it on either side (FlorisBoard's ImeUi).
 * https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
 *
 * Its container is a key's, as the model's deleteButton takes the keys' own background (btn_dialpad_key): GlassKey's
 * shape (IconButtonDefaults.shapes' shape, the one its press morphs from) and its fill, the glass zone with glass on,
 * the zone colour with "Glass effects" off, read from the same places.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/layout/dialpad_view_unthemed.xml#deleteButton
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#GlassKey
 * not ported: GlassKey (in app/src/main/java/com/yaz/dialer/ui/component/GlassKeypad.kt#GlassKey), the press's shape
 * morph (platform: shapeForInteraction is the keypad's own, Delete keeps Material's ripple)
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Backspace(number: String, keySide: Dp, onDelete: () -> Unit, onClear: () -> Unit) {
    val haptics = rememberHaptics()
    val glass = LocalGlass.current
    val shape = IconButtonDefaults.shapes(pressedShape = IconButtonDefaults.largePressedShape).shape
    val base = Modifier.size(keySide).clip(shape)
    if (number.isEmpty()) {
        Spacer(Modifier.size(keySide))
        return
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = (if (glass != null) base.glassZone(shape, glass, lens = 1f) else base.background(MaterialTheme.colorScheme.zone))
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

/** The contacts the typed digits match, each a pane of glass that calls on a tap. */
@Composable
private fun Suggestions(
    typed: String,
    digitsHint: String?,
    wide: Boolean,
    matches: List<T9Match>,
    searchCursor: Map<String, SearchCursorRow>,
    searchActions: List<Int>,
    actionQuery: String,
    rowClickListener: RowClickListener,
    contactsAllowed: Boolean,
    onAllowContacts: () -> Unit,
    onSearchListTouch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // NewSearchFragment's onTouch, the list's touch listener: a touch down anywhere on the list tells
    // onSearchListTouch, never consumed (false), so the list still scrolls and a row still takes its tap; seen on the
    // Initial pass, before the rows. Its ACTION_UP performClick is the rows' own click. The hint with no digits stands
    // where the list is and takes the same touch; the permission's pane alone (the model's EmptyContentView, no digits)
    // does not, its row inside the list (digits typed) does, as any row of the list.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onTouch
    // not ported: performClick (platform: Compose rows click on their own up)
    val currentOnSearchListTouch by rememberUpdatedState(onSearchListTouch)
    val onTouch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                currentOnSearchListTouch()
            }
        }
    }
    // NewSearchFragment's onCreateView sets its search actions (adapter.setSearchActions(getActions())) whatever the
    // permission, then, contacts refused, shows its emptyContentView with the permission's ask (new_permission_no_search,
    // permission_single_turn_on) instead of starting its loaders. Here the ask is one row of the same list as the actions,
    // drawn above them, once digits are typed; with no digits, no action: the ask alone, as before.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#onCreateView
    // not ported: setQuery, showLocationPermission, setLayoutManager, setAdapter, initLoaders, the saved instance's query,
    // updatePositionRunnable (platform: Compose's state and LazyColumn hold them), setImage (platform: no picture
    // in an empty state, Suite U2)
    // The ask as the model's: one line (new_permission_no_search) and one action (permission_single_turn_on), no
    // sentence under it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/values/strings.xml#new_permission_no_search
    val emptyContentView: @Composable (Modifier) -> Unit = { emptyModifier ->
            // A zone on the page: Material 3's extra large corner (ShapeDefaults,
            // https://developer.android.com/reference/kotlin/androidx/compose/material3/ShapeDefaults).
            ZoneSurface(shape = ShapeDefaults.ExtraLarge, modifier = emptyModifier.widthIn(max = 520.dp).fillMaxWidth()) {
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
                    BoldButton(onClick = onAllowContacts) { Text("Allow contacts") }
                }
            }
    }
    if (!contactsAllowed && typed.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.BottomCenter) {
            emptyContentView(Modifier)
        }
        return
    }
    if (typed.isEmpty()) {
        Box(modifier.then(onTouch), contentAlignment = Alignment.Center) {
            // The hint only while it warns (digits_hint VISIBLE in updateDialpadHint's emergency branch alone); it fits
            // the room the keys leave: Compose's TextAutoSize.StepBased takes the largest size that fits, from its
            // style's size down to the suite's 14 sp floor, never cut, never an ellipsis.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/text/TextAutoSize.kt#StepBased
            // not ported: StepBased (Compose's own, called as it is)
            if (digitsHint != null) {
                val style = MaterialTheme.typography.bodyLarge
                Text(
                    digitsHint,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    autoSize = TextAutoSize.StepBased(minFontSize = ReadableMinSize, maxFontSize = style.fontSize)
                )
            }
        }
        return
    }
    // On a phone from the bottom up, so the best match sits right above the
    // number; on a wide window, beside the keys, top down as one reads.
    // What scrolls up under the top fades out, never a hard clip (FloatingFrame's soft edge, the user 2026-11-01), only
    // while rows lie under the top, as ScrollView's getTopFadingEdgeStrength is 0 at the top: the list's own state, its
    // end drawn on top in the phone's reversed list (canScrollForward), its start in the wide one (canScrollBackward).
    // https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/core/java/android/widget/ScrollView.java#getTopFadingEdgeStrength
    // not ported: getTopFadingEdgeStrength's ratio of the scroll to the fade length (platform: LazyListState gives no
    // pixel offset past the first item)
    val listState = rememberLazyListState()
    LazyColumn(
        modifier = modifier.then(onTouch).softTopEdge(
            height = { 0.dp },
            strength = {
                val scrolledUnderTop = if (wide) listState.canScrollBackward else listState.canScrollForward
                if (scrolledUnderTop) 1f else 0f
            }
        ).softBottomEdge(
            // The edge above the digits row fades too while rows lie beyond it (point 170): the phone's reversed list
            // has its start there (canScrollBackward), the wide one its end (canScrollForward).
            // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/ui/component/FloatingPane.kt#softTopEdge
            height = { 0.dp },
            strength = {
                val beyondBottom = if (wide) listState.canScrollForward else listState.canScrollBackward
                if (beyondBottom) 1f else 0f
            }
        ),
        state = listState,
        reverseLayout = !wide,
        verticalArrangement = Arrangement.spacedBy(10.dp, if (wide) Alignment.Top else Alignment.Bottom),
        // The model's rows run the whole width of their list (search_action_layout's FrameLayout, match_parent); capped
        // here at 560 dp, each row stays in the middle of the matches' column on a wide window, never at its start.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/layout/search_action_layout.xml#search_action_image
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        // Contacts refused: the permission's ask above the actions, first of the list on a wide window (top down), last
        // of the phone's reversed list (drawn bottom up, so above the rows before it).
        if (!contactsAllowed && wide) {
            item(key = "permission") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { emptyContentView(Modifier) } }
        }
        // Each match bound with its phone book row at its position, as SearchAdapter's onBindViewHolder binds a
        // SearchContactViewHolder; the lookup keys in the matches' order for shouldShowPhoto's look at the row before
        // (a number from the call log, or a row not read yet, keyed by its own contact). The model's list runs top down,
        // so its row before is the one drawn above: on a phone, where the list stands from the bottom up, the row drawn
        // above a position is position + 1, so the same question is asked of the keys in the order they are drawn (the
        // matches reversed), and the uppermost of a contact's rows carries the name and the photo.
        val rows = matches.map { searchCursor["${it.entry.contactId}/${it.entry.digits}"] }
        val lookupKeys = matches.mapIndexed { i, match -> rows[i]?.lookupKey ?: "contact/${match.entry.contactId}" }
        val drawnKeys = if (wide) lookupKeys else lookupKeys.asReversed()
        itemsIndexed(matches, key = { _, match -> "${match.entry.contactId}/${match.entry.digits}" }) { position, match ->
            SearchContactViewHolder(
                match,
                cursor = rows[position],
                position = position,
                showPhoto = shouldShowPhoto(drawnKeys, if (wide) position else lookupKeys.lastIndex - position),
                query = typed,
                listener = rowClickListener
            )
        }
        // The search actions after the rows, in the same list, as SearchCursorManager counts them last; each bound at
        // its position (getSearchAction(position)) as SearchAdapter's onBindViewHolder binds a SearchActionViewHolder.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchCursorManager.java#getSearchAction
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchCursorManager.java#getRowType
        // not ported: getSearchAction, getRowType (LazyColumn's items give each action its place after the matches)
        itemsIndexed(searchActions, key = { _, action -> "action/$action" }) { index, action ->
            SearchActionViewHolder(action, position = matches.size + index, query = actionQuery, listener = rowClickListener)
        }
        if (!contactsAllowed && !wide) {
            item(key = "permission") { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { emptyContentView(Modifier) } }
        }
    }
}

/**
 * A contact row of the dialpad's matches, drawn as a pane of the app's glass: LineageOS Dialer's
 * SearchContactViewHolder (Apache-2.0, The Android Open Source Project, The LineageOS Project).
 * bind: the name, then the number's type and the number (call_subject_type_and_number; the number alone when the type
 * is empty), the query in them shown in the accent as the app's T9 marks it (highlightName, highlightNumber, where the
 * model's QueryBoldingUtil bolds it). The photo beside the first number of a contact only ([showPhoto],
 * shouldShowPhoto): its other numbers keep the photo's room empty and drop the name, the model's photo INVISIBLE and
 * name GONE. The face is the app's ContactAvatar of the phone book's photo, the provider's own read back and sampled to
 * the size shown (the model's ContactPhotoManager loads its PHOTO_THUMBNAIL_URI).
 * setCallToAction: nothing, or the video camera at the row's end when the carrier says the number takes video calls
 * (getCallToAction), the icon in the icons' colour (?colorIcon), its description description_search_video_call.
 * onClick: the row places a voice call, the call to action a video call, through the [listener] at the row's position.
 * A number from the call log no contact holds (the app's "Recent call", contact id below 0) keeps its number as its name,
 * no type and the default face.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#bind
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#setCallToAction
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#onClick
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/common/res/layout/search_contact_row.xml
 * not ported: bind, setCallToAction, onClick (their steps are this composable's, in their order)
 * not ported: getContactUri (the QuickContactBadge's lookup uri: the face is no tap of its own, the row calls)
 */
@Composable
private fun SearchContactViewHolder(
    match: T9Match,
    cursor: SearchCursorRow?,
    position: Int,
    showPhoto: Boolean,
    query: String,
    listener: RowClickListener
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val accent = MaterialTheme.colorScheme.primary
    val number = match.entry.number
    val name = match.entry.name
    val recent = match.entry.contactId < 0
    val label = if (cursor == null) "" else getLabel(context.resources, cursor.phoneType, cursor.phoneLabel)
    val numberWithQueryBolded = if (match.inName) AnnotatedString(number) else highlightNumber(number, query, accent)
    val secondaryInfo = when {
        recent -> AnnotatedString("Recent call")
        TextUtils.isEmpty(label) -> numberWithQueryBolded
        else -> {
            val info = stringResource(R.string.call_subject_type_and_number, label, number)
            val at = info.lastIndexOf(number)
            if (at < 0) {
                AnnotatedString(info)
            } else {
                buildAnnotatedString {
                    append(info.substring(0, at))
                    append(numberWithQueryBolded)
                    append(info.substring(at + number.length))
                }
            }
        }
    }
    val nameWithQueryBolded = when {
        recent -> highlightNumber(name, query, accent)
        match.inName -> highlightName(name, query, accent)
        else -> AnnotatedString(name)
    }
    val currentAction = getCallToAction(cursor?.carrierPresence ?: 0)
    ZoneSurface(
        shape = ShapeDefaults.ExtraLarge,
        onClick = {
            haptics.tick()
            listener.placeVoiceCall(number, position)
        },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    ) {
        // The row as FlorisBoard's ImeUi row: the call to action (setCallToAction's video camera, moved as it was) laid
        // after the text for END (a right hand) and before the face for START (Settings' Left-handed), as Recents'
        // cards lay their call button; the rest keeps its order.
        // https://raw.githubusercontent.com/florisboard/florisboard/v0.5.2/app/src/main/kotlin/dev/patrickgold/florisboard/FlorisImeService.kt#ImeUi
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#setCallToAction
        // not ported: OneHandedPanel, oneHandedModeScaleFactor and keyboardWeight (nothing is narrowed), the
        // portrait-only test, the Ltr provided around the row, SnyggBox, bottomOffset
        val oneHandedMode = if (LocalLeftHanded.current) OneHandedMode.START else OneHandedMode.END
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            val callToAction: @Composable () -> Unit = {
                when (currentAction) {
                    CallToAction.NONE -> {}
                    CallToAction.VIDEO_CALL -> {
                        // The call to action's own target, a transparent circle of Material's least touch size in the pane.
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(LocalMinimumInteractiveComponentSize.current)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    haptics.tick()
                                    listener.placeVideoCall(number, position)
                                }
                        ) {
                            Icon(
                                painterResource(R.drawable.quantum_ic_videocam_vd_white_24),
                                contentDescription = stringResource(R.string.description_search_video_call),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (oneHandedMode == OneHandedMode.START && currentAction != CallToAction.NONE) {
                callToAction()
                Spacer(Modifier.width(8.dp))
            }
            if (showPhoto) {
                ContactAvatar(if (recent) null else name, match.entry.photo, 44.dp, look = match.entry.look)
            } else {
                // The photo INVISIBLE: its room kept, nothing drawn.
                Spacer(Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                if (showPhoto) {
                    // The name and the number wrap whole on the lines they need, the row growing, as Recents' cards.
                    Text(nameWithQueryBolded, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    secondaryInfo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (oneHandedMode == OneHandedMode.END) callToAction()
        }
    }
}

/**
 * The columns of the phone book's rows the dialpad's matches read, with their indexes: LineageOS Dialer's Projections
 * (Apache-2.0, The Android Open Source Project), CP2_PROJECTION, the names in the primary display order the app shows.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/common/Projections.java
 * not ported: MIME_TYPE, COMPANY_NAME, NICKNAME (their columns are commented out of the model's projection, never read)
 * not ported: CP2_PROJECTION_ALTERNATIVE (the alternative display order: the app's names are the primary ones, as PhoneBook reads them)
 * not ported: DATA_PROJECTION (the directories' search, not the dialpad's)
 */
internal object Projections {
    const val ID = 0
    const val PHONE_TYPE = 1
    const val PHONE_LABEL = 2
    const val PHONE_NUMBER = 3
    const val DISPLAY_NAME = 4
    const val PHOTO_ID = 5
    const val PHOTO_URI = 6
    const val LOOKUP_KEY = 7
    const val CARRIER_PRESENCE = 8
    const val CONTACT_ID = 9
    const val SORT_KEY = 10
    const val SORT_ALTERNATIVE = 11

    val CP2_PROJECTION = arrayOf(
        Phone._ID, // 0
        Phone.TYPE, // 1
        Phone.LABEL, // 2
        Phone.NUMBER, // 3
        Phone.DISPLAY_NAME_PRIMARY, // 4
        Phone.PHOTO_ID, // 5
        Phone.PHOTO_THUMBNAIL_URI, // 6
        Phone.LOOKUP_KEY, // 7
        Phone.CARRIER_PRESENCE, // 8
        Phone.CONTACT_ID, // 9
        Phone.SORT_KEY_PRIMARY, // 10
        Phone.SORT_KEY_ALTERNATIVE // 11
    )
}

/**
 * One row of the phone book's cursor, the columns SearchContactViewHolder's bind, getLabel, shouldShowPhoto and
 * getCallToAction read from it at the row's position (PHONE_TYPE, PHONE_LABEL, LOOKUP_KEY, CARRIER_PRESENCE).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/common/Projections.java
 */
internal class SearchCursorRow(
    val phoneType: Int,
    val phoneLabel: String?,
    val lookupKey: String,
    val carrierPresence: Int
)

/**
 * The phone book's rows behind the matches, keyed by contact and digits as PhoneBook keys its entries (its first row
 * for a number saved twice): LineageOS Dialer's SearchContactsCursorLoader (Apache-2.0, The Android Open Source
 * Project), loadInBackground's nothing without the contacts permission, the query over CP2_PROJECTION where a row has a
 * name and a number (getWhere), read once per phone book change in place of a cursor per query; the matching and its
 * order are the app's T9 (the model's SmartDialCursorLoader).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactsCursorLoader.java#loadInBackground
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactsCursorLoader.java#getWhere
 * not ported: buildUri, getProjection, getSortKey (the filter uri and the sort: T9 filters and orders the matches)
 * not ported: regularSearchLoadInBackground, dialpadSearchLoadInBackground (the app's T9 searches the phone book PhoneBook holds)
 * not ported: SmartDialCursor, RegularSearchCursor, newInstance, convertSmartDialCursorToSearchCursor (the header and merged cursors: LazyColumn lists the matches)
 */
internal fun loadInBackground(context: Context): Map<String, SearchCursorRow> {
    if (!hasContactsReadPermissions(context)) {
        return emptyMap()
    }
    return runCatching {
        context.contentResolver.query(Phone.CONTENT_URI, Projections.CP2_PROJECTION, getWhere(), null, null)?.use { cursor ->
            val rows = HashMap<String, SearchCursorRow>()
            while (cursor.moveToNext()) {
                val number = cursor.getString(Projections.PHONE_NUMBER) ?: continue
                val lookupKey = cursor.getString(Projections.LOOKUP_KEY) ?: continue
                rows.putIfAbsent(
                    "${cursor.getLong(Projections.CONTACT_ID)}/${T9.clean(number)}",
                    SearchCursorRow(
                        phoneType = cursor.getInt(Projections.PHONE_TYPE),
                        phoneLabel = cursor.getString(Projections.PHONE_LABEL),
                        lookupKey = lookupKey,
                        carrierPresence = cursor.getInt(Projections.CARRIER_PRESENCE)
                    )
                )
            }
            rows
        }
    }.getOrNull().orEmpty()
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactsCursorLoader.java#getWhere */
private fun getWhere(): String {
    var where = Projections.CP2_PROJECTION[Projections.DISPLAY_NAME] + " IS NOT NULL"
    where += " AND " + Phone.NUMBER + " IS NOT NULL"
    return where
}

/**
 * The number's type as the phone book names it ("Mobile", "Work", a custom label): SearchContactViewHolder's getLabel,
 * Phone.getTypeLabel, an empty label in place of "Custom" when a custom type has no label.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#getLabel
 */
internal fun getLabel(resources: Resources, numberType: Int, numberLabel: String?): String {
    // Returns empty label instead of "custom" if the custom label is empty.
    if (numberType == Phone.TYPE_CUSTOM && numberLabel.isNullOrEmpty()) {
        return ""
    }
    return Phone.getTypeLabel(resources, numberType, numberLabel).toString()
}

/**
 * Show the contact photo next to only the first number if a contact has multiple numbers: SearchContactViewHolder's
 * shouldShowPhoto, the lookup key of the row against the one before it, the first row always.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#shouldShowPhoto
 */
internal fun shouldShowPhoto(lookupKeys: List<String>, currentPosition: Int): Boolean {
    val currentLookupKey = lookupKeys[currentPosition]
    if (currentPosition > 0) {
        val previousLookupKey = lookupKeys[currentPosition - 1]
        return currentLookupKey != previousLookupKey
    }
    return true
}

/**
 * The different types of actions that can be shown at a row's end: SearchContactViewHolder's CallToAction.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#L52-L61
 */
internal object CallToAction {
    const val NONE = 0
    const val VIDEO_CALL = 1
}

/**
 * A video call when the carrier says the number takes one (Phone.CARRIER_PRESENCE_VT_CAPABLE), else nothing:
 * SearchContactViewHolder's getCallToAction.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#L179-L188
 */
internal fun getCallToAction(carrierPresence: Int): Int {
    if ((carrierPresence and Phone.CARRIER_PRESENCE_VT_CAPABLE) == 1) {
        return CallToAction.VIDEO_CALL
    }
    return CallToAction.NONE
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

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasContactsReadPermissions
private fun hasContactsReadPermissions(context: Context): Boolean =
    hasPermission(context, Manifest.permission.READ_CONTACTS)

internal fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

// The contacts group the app uses, asked whole wherever contacts are asked (the guide, the three tabs, the launcher
// shortcuts' PhoneNumberInteraction): the read for every list, the write for a favourite's star.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L81-L82
internal val allContactsGroupPermissionsUsedInDialer: List<String> =
    listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasContactsWritePermissions
internal fun hasContactsWritePermissions(context: Context): Boolean =
    hasPermission(context, Manifest.permission.WRITE_CONTACTS)

// Returns a list of permissions currently not granted to the application from the supplied list: a subset of
// permissionsList, those that are currently DENIED to the application (getPermissionsCurrentlyDenied).
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#L223-L242
internal fun getPermissionsCurrentlyDenied(context: Context, permissionsList: List<String>): Array<String> {
    val permissionsCurrentlyDenied = ArrayList<String>()
    for (permission in permissionsList) {
        if (!hasPermission(context, permission)) {
            permissionsCurrentlyDenied.add(permission)
        }
    }
    return permissionsCurrentlyDenied.toTypedArray()
}

// LineageOS's PAUSE and WAIT: a 2-second pause (,) and a wait (;) in the dial string.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#L123-L124
private const val PAUSE = ','
private const val WAIT = ';'

/**
 * Returns true of the newDigit parameter can be added at the current selection point, otherwise returns false. Only
 * prevents input of WAIT and PAUSE digits at an unsupported position. Fails early if start == -1 or start is larger
 * than end. LineageOS Dialer's canAddDigit (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#canAddDigit
 */
internal fun canAddDigit(digits: CharSequence, start: Int, end: Int, newDigit: Char): Boolean {
    if (newDigit != WAIT && newDigit != PAUSE) {
        throw IllegalArgumentException("Should not be called for anything other than PAUSE & WAIT")
    }

    // False if no selection, or selection is reversed (end < start)
    if (start == -1 || end < start) {
        return false
    }

    // unsupported selection-out-of-bounds state
    if (start > digits.length || end > digits.length) {
        return false
    }

    // Special digit cannot be the first digit
    if (start == 0) {
        return false
    }

    if (newDigit == WAIT) {
        // preceding char is ';' (WAIT)
        if (digits[start - 1] == WAIT) {
            return false
        }

        // next char is ';' (WAIT)
        if ((digits.length > end) && (digits[end] == WAIT)) {
            return false
        }
    }

    return true
}

/**
 * Updates the dial string (mDigits) after inserting a Pause character (,) or Wait character (;): in place of the
 * selection, or at the end with none, where canAddDigit allows it. LineageOS Dialer's updateDialString (Apache-2.0, The
 * Android Open Source Project), its this.digits the dialpad's digits widget given here.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#updateDialString
 */
internal fun updateDialString(digitsView: EditText, newDigit: Char) {
    if (newDigit != WAIT && newDigit != PAUSE) {
        throw IllegalArgumentException("Not expected for anything other than PAUSE & WAIT")
    }

    var selectionStart: Int
    var selectionEnd: Int

    // SpannableStringBuilder editable_text = new SpannableStringBuilder(mDigits.getText());
    val anchor = digitsView.selectionStart
    val point = digitsView.selectionEnd

    selectionStart = minOf(anchor, point)
    selectionEnd = maxOf(anchor, point)

    if (selectionStart == -1) {
        selectionEnd = digitsView.length()
        selectionStart = selectionEnd
    }

    val digits: Editable = digitsView.text

    if (canAddDigit(digits, selectionStart, selectionEnd, newDigit)) {
        digits.replace(selectionStart, selectionEnd, newDigit.toString())

        if (selectionStart != selectionEnd) {
            // Unselect: back to a regular cursor, just pass the character inserted.
            digitsView.setSelection(selectionStart + 1)
        }
    }
}

/**
 * The overflow's menu, dialpad_options.xml as the model's PopupMenu inflates it: Call via with its submenu, Add 2-sec
 * pause, Add wait, Call with a note, in that order, each by its id (R.id's call_with, menu_2s_pause, menu_add_wait,
 * menu_call_with_note) and its title (dialpadview's add_2sec_pause and add_wait, the app's call_via, the contacts'
 * call_with_a_note); Menu.FIRST the group of the submenu's accounts, each carrying its account in its intent.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/menu/dialpad_options.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/res/values/strings.xml#add_2sec_pause
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/values/cm_strings.xml#call_via
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/contacts/resources/res/values/strings.xml#call_with_a_note
 */
internal const val CALL_WITH = 1
internal const val MENU_2S_PAUSE = 2
internal const val MENU_ADD_WAIT = 3
internal const val MENU_CALL_WITH_NOTE = 4

/** A MenuItem of the overflow's menu: its id, title and group, the states show() sets, its intent and its submenu. */
internal class OptionsMenuItem(val itemId: Int, val title: CharSequence, val groupId: Int = Menu.NONE) {
    var isEnabled = true
    var isVisible = true
    var isChecked = false
    var intent: Intent? = null
    val subMenu: MutableList<OptionsMenuItem> = mutableListOf()
}

/**
 * Called by the containing Activity to tell this Fragment to build an overflow options menu for display by the
 * container when appropriate: LineageOS Dialer's buildOptionsMenu (Apache-2.0, The Android Open Source Project), the
 * PopupMenu it builds with its show(): every item enabled only with digits, Call with a note shown only when an
 * account calls with a subject (CallUtil's isCallWithSubjectSupported); Call via shown only with more than one account
 * calling tel: numbers, its submenu listing them by label, the selected account checked, else Telecom's default one.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#buildOptionsMenu
 * The menu itself is drawn by DialpadOptionsMenu; setGroupCheckable(Menu.FIRST, true, true), one account checked at a
 * time, is its selectable rows; setOnMenuItemClickListener is its onMenuItemClick.
 */
internal fun buildOptionsMenu(): OptionsPopupMenu = OptionsPopupMenu()

internal class OptionsPopupMenu {
    // popupMenu.inflate(R.menu.dialpad_options)
    val menu: List<OptionsMenuItem> = listOf(
        OptionsMenuItem(CALL_WITH, "Call via"),
        OptionsMenuItem(MENU_2S_PAUSE, "Add 2-sec pause"),
        OptionsMenuItem(MENU_ADD_WAIT, "Add wait"),
        OptionsMenuItem(MENU_CALL_WITH_NOTE, "Call with a note")
    )

    fun show(context: Context, isDigitsEmpty: Boolean, selectedAccount: PhoneAccountHandle?) {
        val enable = !isDigitsEmpty
        for (item in menu) {
            item.isEnabled = enable
            if (item.itemId == MENU_CALL_WITH_NOTE) {
                item.isVisible = CallUtil.isCallWithSubjectSupported(context)
            }
        }

        val callWithItem = menu.first { it.itemId == CALL_WITH }
        val accounts: List<PhoneAccount>? = CallUtil.getCallCapablePhoneAccounts(context, PhoneAccount.SCHEME_TEL)
        if (accounts != null && accounts.size > 1) {
            val selected: PhoneAccountHandle? = selectedAccount
                ?: getDefaultOutgoingPhoneAccount(context, PhoneAccount.SCHEME_TEL)

            val callWithMenu = callWithItem.subMenu
            callWithMenu.clear()

            for (account in accounts) {
                val handle = account.accountHandle
                val intent = Intent().putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)

                callWithMenu.add(
                    OptionsMenuItem(Menu.NONE, account.label, groupId = Menu.FIRST).apply {
                        this.intent = intent
                        isChecked = handle == selected
                    }
                )
            }
            callWithItem.isVisible = callWithMenu.any { it.isVisible }
        } else {
            callWithItem.isVisible = false
        }
    }
}

/**
 * The account Telecom calls a scheme with by default, read only with READ_PHONE_STATE: LineageOS Dialer's TelecomUtil
 * (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#L131-L138
 * not ported: getTelecomManager (the system service, read here)
 */
@SuppressLint("MissingPermission")
internal fun getDefaultOutgoingPhoneAccount(context: Context, uriScheme: String): PhoneAccountHandle? {
    if (hasReadPhoneStatePermissions(context)) {
        return context.getSystemService(TelecomManager::class.java)?.getDefaultOutgoingPhoneAccount(uriScheme)
    }
    return null
}

/**
 * Creates an intent to start a new outgoing call: LineageOS Dialer's CallIntentBuilder (Apache-2.0, The Android Open
 * Source Project), its build() giving the extras of the call's intent, which the model's PreCall hands to
 * TelecomManager.placeCall with the intent's data (TelecomUtil's placeCall), as Dialing.call takes them: the video
 * state, the account when one is set, the subject when there is one.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callintent/CallIntentBuilder.java#build
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callintent/CallIntentBuilder.java#setPhoneAccountHandle
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callintent/CallIntentBuilder.java#setIsVideoCall
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callintent/CallIntentBuilder.java#setCallSubject
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#placeCall
 * not ported: placeCall (Dialing.call places it), getPhoneAccountHandle, isVideoCall (nothing reads them back)
 * not ported: inCallUiIntentExtras, CallSpecificAppData, setAllowAssistedDial (EXTRA_OUTGOING_CALL_EXTRAS's creation time and initiation type for the model's logging; assisted dialing is point 31), getUri (Dialing makes the number's Uri)
 */
internal class CallIntentBuilder {
    private var phoneAccountHandle: PhoneAccountHandle? = null
    private var isVideoCall = false
    private var callSubject: String? = null
    private val placeCallExtras = Bundle()

    fun setPhoneAccountHandle(accountHandle: PhoneAccountHandle?): CallIntentBuilder {
        this.phoneAccountHandle = accountHandle
        return this
    }

    fun setIsVideoCall(isVideoCall: Boolean): CallIntentBuilder {
        this.isVideoCall = isVideoCall
        return this
    }

    fun setCallSubject(callSubject: String?): CallIntentBuilder {
        this.callSubject = callSubject
        return this
    }

    fun build(): Bundle {
        val intent = Bundle()

        intent.putInt(
            TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
            if (isVideoCall) VideoProfile.STATE_BIDIRECTIONAL else VideoProfile.STATE_AUDIO_ONLY
        )

        if (phoneAccountHandle != null) {
            intent.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
        }

        if (!TextUtils.isEmpty(callSubject)) {
            intent.putString(TelecomManager.EXTRA_CALL_SUBJECT, callSubject)
        }

        intent.putAll(placeCallExtras)

        return intent
    }
}

/**
 * The search actions SearchActionViewHolder shows: LineageOS Dialer's Action (Apache-2.0, The Android Open Source
 * Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchActionViewHolder.java#Action
 */
internal object Action {
    const val INVALID = 0

    /** Opens the prompt to create a new contact. */
    const val CREATE_NEW_CONTACT = 1

    /** Opens a prompt to add to an existing contact. */
    const val ADD_TO_CONTACT = 2

    /** Opens the SMS conversation with the default SMS app. */
    const val SEND_SMS = 3

    /** Attempts to make a VILTE call to the number. */
    const val MAKE_VILTE_CALL = 4

    /** Places a voice call to the number. */
    const val MAKE_VOICE_CALL = 5
}

/** Where a search was started: NewSearchFragment's CallInitiationType, regular search or the dialpad's. */
internal enum class CallInitiationType { REGULAR_SEARCH, DIALPAD }

/**
 * Returns a list of search actions to be shown in the search results.
 *
 * List will be empty if query is 1 or 0 characters or the query isn't from the Dialpad. For the list of supported
 * actions, see [Action]. LineageOS Dialer's NewSearchFragment (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#getActions
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/NewSearchFragment.java#isRegularSearch
 */
internal fun getActions(context: Context, query: String?, callInitiationType: CallInitiationType): List<Int> {
    val isDialableNumber = PhoneNumberUtils.isGlobalPhoneNumber(query)
    val nonDialableQueryInRegularSearch = isRegularSearch(callInitiationType) && !isDialableNumber
    if (query == null || TextUtils.isEmpty(query) || query.length == 1 || nonDialableQueryInRegularSearch) {
        return emptyList()
    }

    val actions = ArrayList<Int>()
    if (!isRegularSearch(callInitiationType)) {
        actions.add(Action.CREATE_NEW_CONTACT)
        actions.add(Action.ADD_TO_CONTACT)
    }

    if (isRegularSearch(callInitiationType) && isDialableNumber) {
        actions.add(Action.MAKE_VOICE_CALL)
    }

    actions.add(Action.SEND_SMS)
    if (CallUtil.isVideoEnabled(context)) {
        actions.add(Action.MAKE_VILTE_CALL)
    }

    return actions
}

// Returns true if currently in Regular Search (as opposed to Dialpad Search).
private fun isRegularSearch(callInitiationType: CallInitiationType): Boolean =
    callInitiationType == CallInitiationType.REGULAR_SEARCH

/**
 * Strips a phone number of unnecessary characters (spaces, dashes, etc.): the dialpad's query, as MainSearchController's
 * onDialpadQueryChanged gives the digits to the search, SmartDialNameMatcher's normalizeNumber keeping the dialpad's
 * numeric characters (CompositeSmartDialMap's isValidDialpadNumericChar, SmartDialMap's: 0 to 9).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/smartdial/util/SmartDialNameMatcher.java#normalizeNumber
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/smartdial/map/SmartDialMap.java#isValidDialpadNumericChar
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onDialpadQueryChanged
 * not ported: onDialpadQueryChanged (DialpadScreen gives the number to normalizeNumber and getActions), getExtraMap (CompositeSmartDialMap's map of the language: its numeric characters are SmartDialMap's 0 to 9 too, so no context is read)
 */
internal fun normalizeNumber(number: String, offset: Int = 0): String {
    val s = StringBuilder()
    for (i in offset until number.length) {
        val ch = number[i]
        if (isValidDialpadNumericChar(ch)) {
            s.append(ch)
        }
    }
    return s.toString()
}

private fun isValidDialpadNumericChar(ch: Char): Boolean = '0' <= ch && ch <= '9'

/** Interface of possible actions that can be performed by search elements: LineageOS Dialer's RowClickListener.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/common/RowClickListener.java
 */
internal interface RowClickListener {

    /**
     * Places a traditional voice call.
     *
     * @param ranking position in the list relative to the other elements
     */
    fun placeVoiceCall(phoneNumber: String, ranking: Int)

    /**
     * Places an IMS video call.
     *
     * @param ranking position in the list relative to the other elements
     */
    fun placeVideoCall(phoneNumber: String, ranking: Int)
}

/**
 * Utilities for creation of intents in Dialer: LineageOS Dialer's IntentUtil (Apache-2.0, The Android Open Source
 * Project), the search actions' intents.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/IntentUtil.java
 */
private const val SMS_URI_PREFIX = "sms:"
private const val NO_PHONE_TYPE = -1

private fun getSendSmsIntent(phoneNumber: CharSequence): Intent =
    Intent(Intent.ACTION_SENDTO, Uri.parse(SMS_URI_PREFIX + phoneNumber))

private fun getNewContactIntent(): Intent =
    Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

private fun getNewContactIntent(phoneNumber: CharSequence): Intent =
    getNewContactIntent(null /* name */, phoneNumber /* phoneNumber */, NO_PHONE_TYPE)

private fun getNewContactIntent(name: CharSequence?, phoneNumber: CharSequence?, phoneNumberType: Int): Intent {
    val intent = getNewContactIntent()
    populateContactIntent(intent, name, phoneNumber, phoneNumberType)
    return intent
}

private fun getAddToExistingContactIntent(): Intent {
    val intent = Intent(Intent.ACTION_INSERT_OR_EDIT)
    intent.setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
    return intent
}

private fun getAddToExistingContactIntent(phoneNumber: CharSequence): Intent =
    getAddToExistingContactIntent(null /* name */, phoneNumber /* phoneNumber */, NO_PHONE_TYPE)

private fun getAddToExistingContactIntent(name: CharSequence?, phoneNumber: CharSequence?, phoneNumberType: Int): Intent {
    val intent = getAddToExistingContactIntent()
    populateContactIntent(intent, name, phoneNumber, phoneNumberType)
    return intent
}

private fun populateContactIntent(intent: Intent, name: CharSequence?, phoneNumber: CharSequence?, phoneNumberType: Int) {
    if (phoneNumber != null) {
        intent.putExtra(ContactsContract.Intents.Insert.PHONE, phoneNumber)
    }
    if (name != null) {
        intent.putExtra(ContactsContract.Intents.Insert.NAME, name)
    }
    if (phoneNumberType != NO_PHONE_TYPE) {
        intent.putExtra(ContactsContract.Intents.Insert.PHONE_TYPE, phoneNumberType)
    }
}

/**
 * Attempts to start an activity and displays a toast with a provided error message if the activity is not found,
 * instead of throwing an exception; the default message the model's activity_not_available. DialerUtils' (Apache-2.0,
 * The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/DialerUtils.java#L60-L111
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/res/values/strings.xml#activity_not_available
 * not ported: TouchPointManager, shouldWarnForOutgoingWps, placeCallOrMakeToast (its ACTION_CALL branch: the search actions' intents never call)
 */
private fun startActivityWithErrorToast(
    context: Context,
    intent: Intent,
    msg: String = "No app for that on this device"
) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }
}

/**
 * A search action's row, under the matches in their list: SearchActionViewHolder (Apache-2.0, The Android Open Source
 * Project), setAction's words and icon for each action, onClick's intent or call (a new contact with the number, the
 * contacts' insert or edit with it, an SMS to it, a video or a voice call through [listener]); its look
 * search_action_layout.xml's, the icon in the face's place and the words where the name stands, drawn as the matches'
 * own rows (SearchContactViewHolder, MatchRow before it), the icon in the icons' colour (?colorIcon).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchActionViewHolder.java#setAction
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/SearchActionViewHolder.java#onClick
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/layout/search_action_layout.xml
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/res/values/strings.xml#search_shortcut_create_new_contact
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/values/strings.xml#search_shortcut_make_voice_call
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/widget/res/values/strings.xml#add_contact_not_available
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#MatchRow
 * not ported: MatchRow (the matches' row, beside it: only its look comes over)
 */
@Composable
private fun SearchActionViewHolder(action: Int, position: Int, query: String, listener: RowClickListener) {
    val context = LocalContext.current
    val haptics = rememberHaptics()

    fun setAction(action: Int, query: String): Pair<String, ImageVector> =
        when (action) {
            Action.ADD_TO_CONTACT -> "Add to a contact" to AppIcons.PersonAdd
            Action.CREATE_NEW_CONTACT -> "Create new contact" to AppIcons.PersonAdd
            Action.MAKE_VILTE_CALL -> "Make video call" to AppIcons.Videocam
            Action.SEND_SMS -> "Send SMS" to AppIcons.Message
            Action.MAKE_VOICE_CALL -> "Call $query" to AppIcons.Call
            else -> throw IllegalStateException("Invalid action: $action")
        }

    fun onClick() {
        when (action) {
            Action.ADD_TO_CONTACT -> {
                val intent = getAddToExistingContactIntent(query)
                val errorString = "No contacts app available"
                startActivityWithErrorToast(context, intent, errorString)
            }

            Action.CREATE_NEW_CONTACT -> {
                val intent = getNewContactIntent(query)
                startActivityWithErrorToast(context, intent)
            }

            Action.MAKE_VILTE_CALL -> listener.placeVideoCall(query, position)

            Action.SEND_SMS -> {
                val intent = getSendSmsIntent(query)
                startActivityWithErrorToast(context, intent)
            }

            Action.MAKE_VOICE_CALL -> listener.placeVoiceCall(query, position)

            else -> throw IllegalStateException("Invalid action: $action")
        }
    }

    val (actionText, actionImage) = setAction(action, query)
    ZoneSurface(
        shape = ShapeDefaults.ExtraLarge,
        onClick = {
            haptics.tick()
            onClick()
        },
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            // search_action_image: a bare icon of 24 dp (48 dp less its 12 dp of padding), tinted as an icon (?colorIcon),
            // no container of its own, centred in the room the matches' face takes so the text lines up with their names.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/list/res/layout/search_action_layout.xml#search_action_image
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(actionImage, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            }
            Text(
                actionText,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(start = 14.dp)
            )
        }
    }
}

/**
 * The overflow's menu shown, as the model's PopupMenu shows dialpad_options anchored on its button (new
 * PopupMenu(getActivity(), invoker)), drawn as the app's menus (point 168's word): the kit's GlassMenu anchored on the
 * three-dot button, which never moves, its rows under it. The visible items in their order (show() sets which):
 * Add 2-sec pause, Add wait and Call with a note as actions in a first group; Call via's submenu, its accounts
 * (setGroupCheckable(Menu.FIRST, true, true)), as a second group, the checked one selected. A click hands the item to
 * onMenuItemClick and the menu closes, as a PopupMenu closes once an item is clicked.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#buildOptionsMenu
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt#DropdownMenuPopupContent
 * not ported: GlassMenu (the kit's copy in ui/component, called as it is), popupMenu.inflate and
 * setOnMenuItemClickListener (platform: the items are OptionsPopupMenu's list, the click their row's action), Call
 * via's own row opening its submenu (point 95: its accounts are the second group), an item disabled with no digits
 * (platform: the button is faded out and not tapped without digits, so show() enables every item it opens with; a
 * disabled one stays out)
 */
@Composable
private fun DialpadOptionsMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    popupMenu: OptionsPopupMenu,
    onMenuItemClick: (OptionsMenuItem) -> Boolean
) {
    GlassMenu(expanded = expanded, onDismissRequest = onDismissRequest) {
        val callWithItem = popupMenu.menu.first { it.itemId == CALL_WITH }
        val actions = popupMenu.menu.filter { it.isVisible && it.isEnabled && it.itemId != CALL_WITH }
        val callVia = callWithItem.isVisible && callWithItem.isEnabled && callWithItem.subMenu.any { it.isVisible }
        val count = listOf(actions.isNotEmpty(), callVia).count { it }
        if (actions.isNotEmpty()) {
            DropdownMenuGroup(index = 0, count = count) {
                actions.forEach { item ->
                    val icon = when (item.itemId) {
                        MENU_2S_PAUSE -> AppIcons.Hold
                        MENU_ADD_WAIT -> AppIcons.Recents
                        else -> CallNote
                    }
                    DropdownMenuItem(
                        text = item.title.toString(),
                        leadingIcon = { Icon(icon, contentDescription = null) },
                        onClick = {
                            onDismissRequest()
                            onMenuItemClick(item)
                        }
                    )
                }
            }
        }
        if (callVia) {
            DropdownMenuGroup(index = count - 1, count = count) {
                CallViaRows(callWithItem, onMenuItemClick, onDismissRequest)
            }
        }
    }
}

/**
 * Call via's accounts as the menu's rows, one per visible item of its submenu, the checked one selected, a click handed
 * to [onMenuItemClick] and the menu closed: the dialpad's three-dot menu and the number page's Call via list the
 * accounts alike.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#DialpadOptionsMenu
 * not ported: DialpadOptionsMenu's first group, Add 2-sec pause, Add wait and Call with a note (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#DialpadOptionsMenu)
 * not ported: buildOptionsMenu (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#DialpadOptionsMenu)
 * not ported: DropdownMenuPopupContent (in app/src/main/java/com/yaz/dialer/ui/component/GlassMenu.kt#GlassMenu)
 * not ported: show (in app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#show)
 */
@Composable
internal fun CallViaRows(callWithItem: OptionsMenuItem, onMenuItemClick: (OptionsMenuItem) -> Boolean, onDismissRequest: () -> Unit) {
    callWithItem.subMenu.filter { it.isVisible }.forEach { item ->
        SelectableDropdownMenuItem(
            selected = item.isChecked,
            onClick = {
                onDismissRequest()
                onMenuItemClick(item)
            },
            text = item.title.toString()
        )
    }
}
