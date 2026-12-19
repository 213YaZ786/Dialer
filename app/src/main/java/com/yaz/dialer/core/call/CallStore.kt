package com.yaz.dialer.core.call

import android.content.Context
import com.yaz.dialer.data.settings.PreferredSimStore
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.core.shortcuts.ShortcutUsageReporter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.Call
import android.telecom.Connection
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID
import android.telephony.TelephonyManager
import android.widget.Toast
import com.yaz.dialer.R
import com.yaz.dialer.core.helplines.SensitivePhoneNumbers
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a call stands, in the words the call screen needs. */
enum class CallPhase { CHOOSE_SIM, DIALING, RINGING, ACTIVE, HOLDING, ENDED }

/**
 * A SIM, or any account a call can go out on, as Telecom offers it; not [enabled] while a call goes on over another
 * SIM, with its [hint] (SelectPhoneAccountDialogOptions.Entry's enabled and hint, PreferredAccountWorker).
 */
data class SimChoice(val handle: PhoneAccountHandle, val label: String, val enabled: Boolean = true, val hint: String? = null)

data class CallInfo(
    /** Stable for the life of the call, for keys and notification actions. */
    val id: Int,
    val phase: CallPhase,
    /** The contact's name when the number is saved, or the network's caller name. */
    val name: String?,
    /** The number as people write it, or what stands for it when it is hidden. */
    val number: String,
    /** When the call was connected, 0 before. Drives the timer. */
    val connectedAt: Long,
    val isConference: Boolean,
    val canHold: Boolean,
    val canMute: Boolean,
    val canMerge: Boolean,
    val canSwap: Boolean,
    /** Why it ended, in the network's own words when it gave any. */
    val endedReason: String?,
    val sims: List<SimChoice>,
    /**
     * The SIM chooser may offer "Remember this choice": the number is one contact's (the model's
     * SelectPhoneAccountDialogOptions canSetDefault, PreferredAccountWorker).
     */
    val canSetDefault: Boolean = false,
    /** The people of a conference, each its own call inside it. */
    val participants: List<Participant> = emptyList(),
    /** A ringing call that can be declined with a text, and the replies offered. */
    val canReplyByText: Boolean = false,
    val replies: List<String> = emptyList(),
    /** Placed from this phone, not received. */
    val outgoing: Boolean = false,
    /** Over Wi-Fi calling rather than the mobile network. */
    val wifi: Boolean = false,
    /** High definition voice (VoLTE, VoNR, Wi-Fi calling). */
    val hd: Boolean = false,
    /**
     * A work call and a forwarded one, as CallCardPresenter#updatePrimaryCallState sets isWorkCall (Telecom's
     * PROPERTY_ENTERPRISE_CALL) and isForwardedNumber (a last forwarded number, or the network's forwarded event).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallCardPresenter.java#updatePrimaryCallState
     * not ported: updatePrimaryCallState (the presenter's: CallStore builds CallInfo; only its isWorkCall and isForwardedNumber lines come over)
     */
    val work: Boolean = false,
    val forwarded: Boolean = false,
    /** What the network says of the caller's number (STIR/SHAKEN): checked, failed, or not known. */
    val numberCheck: NumberCheck = NumberCheck.NONE,
    /** Over the messaging app's end-to-end encrypted line (a self-managed call), not the phone network. */
    val encrypted: Boolean = false,
    /** A video call: the other side's picture and one's own. */
    val video: Boolean = false,
    /** Telecom's video state of the call (VideoProfile's STATE_ flags): whether each side's picture is sent. */
    val videoState: Int = android.telecom.VideoProfile.STATE_BIDIRECTIONAL,
    /**
     * Real-time text is on for the call, DialerCall's isActiveRttCall (Telecom's isRttActive).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isActiveRttCall
     */
    val isActiveRttCall: Boolean = false,
    /** The SIM the call goes over, or -1 when it is not known (or not a SIM's call). */
    val subId: Int = -1,
    /** Answered here, the other side's line not yet connected: shown as "Connecting", not as ringing. */
    val connecting: Boolean = false,
    /** The digits after a wait ";" of the number dialled, held by Telecom until the user sends them or not; null when none wait. */
    val postDialWait: String? = null,
    /**
     * What the call goes over, in words: the line's status hint (a Wi-Fi network's name), else the SIM's label when
     * more than one account can call (CallCardPresenter's getConnectionLabel); null when there is nothing to say.
     */
    val connectionLabel: String? = null,
    /**
     * The call subject, or null if none specified, and whether the call's phone account supports call subjects, as
     * DialerCall's getCallSubject and isCallSubjectSupported give them. The subject is text from outside: shown only as
     * plain text, never logged.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getCallSubject
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallSubjectSupported
     */
    val callSubject: String? = null,
    val isCallSubjectSupported: Boolean = false,
    /** Telecom's presentation of the number (TelecomManager.PRESENTATION_*), DialerCall's getNumberPresentation. */
    val numberPresentation: Int = TelecomManager.PRESENTATION_ALLOWED
) {
    /** What the screen shows big: the name, else the number. */
    val title: String get() = name?.takeIf { it.isNotBlank() } ?: number

    /**
     * The call subject as the call screen and the notification show it, one test for both: there is one, the call's
     * account supports call subjects (DialerCall's isCallSubjectSupported, CallStore's) and the number is shown
     * (StatusBarNotifier's PRESENTATION_ALLOWED); wrapped by BidiFormatter's unicodeWrap, so its own direction marks
     * stay inside it. Null when nothing is to be shown.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallSubjectSupported
     */
    fun shownCallSubject(): String? {
        if (android.text.TextUtils.isEmpty(callSubject) || !isCallSubjectSupported ||
            numberPresentation != TelecomManager.PRESENTATION_ALLOWED
        ) {
            return null
        }
        return android.text.BidiFormatter.getInstance().unicodeWrap(callSubject)
    }
}

/** One person in a conference: they can be talked to alone, or let go. */
data class Participant(val id: Int, val title: String, val canSplit: Boolean, val canHangUp: Boolean)

/** The network's check of an incoming number, as French and US carriers do it now. */
enum class NumberCheck { NONE, VERIFIED, FAILED }

/** Where the sound of the call goes. */
data class AudioRoute(val kind: Kind, val label: String) {
    enum class Kind { EARPIECE, SPEAKER, BLUETOOTH, WIRED, OTHER }
}

data class CallsState(
    val calls: List<CallInfo> = emptyList(),
    val muted: Boolean = false,
    val route: AudioRoute? = null,
    val routes: List<AudioRoute> = emptyList()
) {
    /** The call the screen is about: ringing first, then the live one, then the rest. */
    val primary: CallInfo?
        get() = calls.firstOrNull { it.phase == CallPhase.RINGING }
            ?: calls.firstOrNull { it.phase == CallPhase.CHOOSE_SIM }
            ?: calls.firstOrNull { it.phase == CallPhase.ACTIVE || it.phase == CallPhase.DIALING }
            ?: calls.firstOrNull { it.phase == CallPhase.HOLDING }
            ?: calls.firstOrNull()

    /** Another call waiting on hold while the primary one goes on. */
    val secondary: CallInfo?
        get() = primary?.let { p -> calls.firstOrNull { it.id != p.id && it.phase != CallPhase.ENDED } }

    val anyRinging: Boolean get() = calls.any { it.phase == CallPhase.RINGING }
    val anyLive: Boolean get() = calls.any { it.phase != CallPhase.ENDED }
}

/**
 * The dialog open over the call screen, InCallActivity's errorDialog and its international call fragment: one at a
 * time, as dismissPendingDialogs closes the one before; one kind per InCallPresenter listener that opens one
 * (onDisconnect, onHandoverToWifiFailed, onInternationalCallOnWifi). CallDialogs.kt draws it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#dismissPendingDialogs
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onHandoverToWifiFailed
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onInternationalCallOnWifi
 * not ported: dismissPendingDialogs (one slot: a new dialog replaces the open one; no SIM chooser or answer screen dialog here)
 * not ported: onHandoverToWifiFailed (CallStore's own, below: only its dialog's kind here)
 * not ported: onInternationalCallOnWifi (CallStore's own, below: only its dialog's kind here)
 */
sealed interface CallDialog {
    val callId: Int

    /** A call that disconnected with a cause the user should hear of (DisconnectMessage's dialog). */
    data class Disconnect(override val callId: Int, val content: DisconnectDialogContent) : CallDialog

    /** A video call could not move to Wi-Fi (EVENT_HANDOVER_TO_WIFI_FAILED). */
    data class HandoverToWifiFailed(override val callId: Int) : CallDialog

    /** An international number called over Wi-Fi calling (EVENT_NOTIFY_INTERNATIONAL_CALL_ON_WFC). */
    data class InternationalCallOnWifi(override val callId: Int) : CallDialog
}

/**
 * Told the calls each time they change, as LineageOS InCallUI's InCallPresenter.InCallStateListener is told by
 * InCallPresenter#onCallListChange; CallStore is its CallList.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#InCallStateListener
 * not ported: oldState, newState (InCallState: none of the listeners reads them)
 */
fun interface InCallStateListener {
    fun onStateChange(callList: CallStore)
}

/**
 * What the system hands the app about its calls, kept in one place.
 *
 * Telecom gives the calls to the InCallService, which can live without any
 * screen. The call screen and the notifications only read this state and
 * ask for actions here; the service does what needs its own powers (audio
 * routes, mute) through [Controls], set while it is bound.
 */
class CallStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    /** The SIMs remembered per contact (PreferredSimFallbackProvider's table). */
    private val preferredSims: PreferredSimStore = PreferredSimStore(context)
) {

    /** What only the bound InCallService can do. */
    interface Controls {
        fun applyMute(muted: Boolean)
        fun applyRoute(route: AudioRoute)
    }

    /**
     * The call screen is in front of the user. A ringing call then needs no
     * banner over it: the screen already offers Answer and Decline.
     */
    private val _screenShown = MutableStateFlow(false)
    val screenShown: StateFlow<Boolean> = _screenShown.asStateFlow()
    fun screenShown(shown: Boolean) { _screenShown.value = shown }

    private val _state = MutableStateFlow(CallsState())
    val state: StateFlow<CallsState> = _state.asStateFlow()

    private val ids = AtomicInteger(0)
    private val answeredHere = HashSet<Int>()
    private val calls = LinkedHashMap<Int, Call>()

    init {
        // A private name of the Contacts app arrives after the call does: the calls are shown again with it.
        scope.launch(kotlinx.coroutines.Dispatchers.Main) {
            androidx.compose.runtime.snapshotFlow { com.yaz.dialer.core.dial.PrivateNames.version.intValue }.collect { if (calls.isNotEmpty()) publish() }
        }
    }
    private val ended = HashMap<Int, CallInfo>()
    private val callbacks = HashMap<Int, Call.Callback>()
    // The digits each call's wait ";" holds back, until the user answers or the call ends.
    private val postDialWaits = HashMap<Int, String>()
    // Each call's lastForwardedNumber, and the calls whose isCallForwarded is set: the fields DialerCall keeps for its call.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L143-L144
    private val lastForwardedNumber = HashMap<Int, String?>()
    private val forwardedCalls = HashSet<Int>()
    // Each call's callSubject, its phoneAccountHandle and isCallSubjectSupported, the fields DialerCall keeps for its call.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L145-L194
    private val callSubject = HashMap<Int, String?>()
    private val phoneAccountHandle = HashMap<Int, PhoneAccountHandle?>()
    private val isCallSubjectSupported = HashMap<Int, Boolean>()
    // Each call's number and whether it is a helpline's, tested once per number: isSensitiveNumber asks the SIMs, and
    // info() runs on the main thread at each change of the call.
    private val sensitiveNumbers = HashMap<Int, Pair<String, Boolean>>()
    // Each call's handover toasts already shown and its "Do not show this again", the fields DialerCall keeps for its
    // call; and CallList's pendingDisconnectCalls, the ended calls kept while their dialog is open.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L138-L140
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#L75
    private val hasShownLteToWiFiHandoverToast = HashSet<Int>()
    private val hasShownWiFiToLteHandoverToast = HashSet<Int>()
    private val doNotShowDialogForHandoffToWifiFailure = HashSet<Int>()
    private val pendingDisconnectCalls = HashSet<Int>()
    // Each call waiting for its account: the worker asked once (InCallActivity's showPhoneAccountSelectionDialog), its
    // chooser's options once it answered, and the call's PreferredAccountRecorder (DialerCall's
    // setPreferredAccountRecorder).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L173
    private val accountAsked = HashSet<Int>()
    private val selectPhoneAccountDialogOptions = HashMap<Int, SelectPhoneAccountDialogOptions>()
    private val preferredAccountRecorder = HashMap<Int, PreferredAccountRecorder>()

    // Each call's panels whose buttons have played their entrance (CallControls.kt's Appear), kept with the call as its
    // handover toasts are, in memory, so the call screen made again for the same call (a return from the island, a
    // panel swapped back) shows its buttons in place and a new call plays it; forgotten when the call leaves (remove).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#L271-L273
    // not ported: hasShownLteToWiFiHandoverToast, hasShownWiFiToLteHandoverToast, doNotShowDialogForHandoffToWifiFailure (in app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#CallStore)
    private val hasShownAppear = HashSet<Pair<Int, String>>()

    // As showWifiHandoverAlertAsToast and setDoNotShowDialogForHandoffToWifiFailure read and set their call's flag.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#L772-L776
    // not ported: showWifiHandoverAlertAsToast, setDoNotShowDialogForHandoffToWifiFailure, doNotShowDialogForHandoffToWifiFailure (in app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#CallStore)
    fun hasShownAppear(id: Int, panel: String): Boolean = (id to panel) in hasShownAppear

    fun setHasShownAppear(id: Int, panel: String, bool: Boolean) {
        if (bool) hasShownAppear.add(id to panel) else hasShownAppear.remove(id to panel)
    }

    // The dialog open over the call screen (InCallActivity's errorDialog), null when none.
    private val _dialog = MutableStateFlow<CallDialog?>(null)
    val dialog: StateFlow<CallDialog?> = _dialog.asStateFlow()
    var controls: Controls? = null

    // InCallPresenter's listeners, a set as the model's (a single shard), and what its setUp makes while Telecom is
    // bound: the vibration and Do Not Disturb handlers.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#L96-L116
    private val listeners: MutableSet<InCallStateListener> =
        Collections.newSetFromMap(ConcurrentHashMap<InCallStateListener, Boolean>(8, 0.9f, 1))
    private var vibrationHandler: InCallVibrationHandler? = null
    private var dndHandler: InCallDndHandler? = null
    private var serviceConnected = false

    /**
     * InCallPresenter#setUp, its handlers' part: the vibration and Do Not Disturb handlers made and listening to the
     * calls. Telecom binds the InCallService while there is a call, the model's setUp runs at that bind; here it runs
     * when the first call comes (add), the model's serviceConnected guarding a second.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#L284-L357
     * not ported: statusBarNotifier, externalCallNotifier, contactInfoCache, proximitySensor, themeColorManager,
     * externalCallList, spamCallListListener, activeCallsListener, VideoPauseController, AudioModeProvider,
     * MotorolaInCallUiNotifier, Trace (CallNotifier, the call screen's proximity lock and DialerInCallService's audio
     * are the app's own; no external calls, spam list, video pause or Motorola notice), its IllegalStateException
     * (one CallStore for the app's one context)
     */
    fun setUp() {
        if (serviceConnected) {
            return
        }

        vibrationHandler = InCallVibrationHandler(context, settings)
        addListener(vibrationHandler!!)

        dndHandler = InCallDndHandler(context, settings)
        addListener(dndHandler!!)

        // This only gets called by the service so this is okay.
        serviceConnected = true
    }

    /**
     * InCallPresenter#tearDown and its attemptCleanup, the handlers' part: when the last call has gone (Telecom
     * unbinds then), they stop listening and are let go; the vibration handler's messages are removed with it (the
     * 45-second one is already gone with its call, handleCallEnd).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#tearDown
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#attemptCleanup
     * not ported: clearOnDisconnect, isReadyForTearDown, cleanupSurfaces, contactInfoCache, proximitySensor,
     * statusBarNotifier, externalCallNotifier, VideoPauseController, AudioModeProvider and the other listener lists
     * (none of them is here; the call screen holds nothing of the handlers, so the tear down does not wait for it)
     */
    fun tearDown() {
        serviceConnected = false

        attemptCleanup()
    }

    private fun attemptCleanup() {
        if (vibrationHandler != null) {
            removeListener(vibrationHandler)
            vibrationHandler!!.removeCallbacksAndMessages(null)
        }
        vibrationHandler = null

        if (dndHandler != null) {
            removeListener(dndHandler)
        }
        dndHandler = null
    }

    // InCallPresenter#addListener and #removeListener.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#addListener
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#removeListener
    fun addListener(listener: InCallStateListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: InCallStateListener?) {
        if (listener != null) {
            listeners.remove(listener)
        }
    }

    // CallList's getters the listeners read, over the calls Telecom gave: DialerCallState is Telecom's Call.STATE_*
    // as DialerCall#translateState maps the states asked here (RINGING its INCOMING, DIALING, PULLING_CALL its PULLING,
    // ACTIVE, HOLDING its ONHOLD), and a call inside a conference is DialerCall#getState's CONFERENCED, none of them.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getOutgoingOrActive
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getOutgoingCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getActiveCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getBackgroundCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getIncomingCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getFirstCallWithState
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getCallWithState
    // not ported: REDIALING (DialerCall's own state, no Telecom state is it) and CALL_WAITING (Telecom's RINGING too:
    // getIncomingCall's second lookup finds what its first does)
    fun getOutgoingOrActive(): Call? {
        var retval = getOutgoingCall()
        if (retval == null) {
            retval = getActiveCall()
        }
        return retval
    }

    fun getOutgoingCall(): Call? {
        var call = getFirstCallWithState(Call.STATE_DIALING)
        if (call == null) {
            call = getFirstCallWithState(Call.STATE_PULLING_CALL)
        }
        return call
    }

    fun getActiveCall(): Call? = getFirstCallWithState(Call.STATE_ACTIVE)

    fun getBackgroundCall(): Call? = getFirstCallWithState(Call.STATE_HOLDING)

    fun getIncomingCall(): Call? = getFirstCallWithState(Call.STATE_RINGING)

    fun getFirstCallWithState(state: Int): Call? = getCallWithState(state, 0)

    fun getCallWithState(state: Int, positionToFind: Int): Call? {
        var retval: Call? = null
        var position = 0
        for (call in calls.values) {
            if (call.parent == null && call.details.state == state) {
                if (position >= positionToFind) {
                    retval = call
                    break
                } else {
                    position++
                }
            }
        }

        return retval
    }

    /**
     * Handles the green CALL key while in-call, LineageOS InCallUI's InCallPresenter#handleCallKey: it answers a call
     * ringing (as audio), merges or swaps a conference, takes back a held call, and always consumes the key. Its
     * answer, merge and swap are the app's answer (DialerCall#answer), merge and swap (TelecomAdapter's), by id.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#handleCallKey
     * not ported: the LogUtil.v lines (the app logs nothing of a call)
     *
     * @return true if we consumed the event.
     */
    fun handleCallKey(): Boolean {
        // The green CALL button means either "Answer", "Unhold", or
        // "Swap calls", or can be a no-op, depending on the current state
        // of the Phone.

        /** INCOMING CALL */
        val incomingCall = getIncomingCall()

        // (1) Attempt to answer a call
        if (incomingCall != null) {
            idOf(incomingCall)?.let { answer(it, VideoProfile.STATE_AUDIO_ONLY) }
            return true
        }

        /** STATE_ACTIVE CALL */
        val activeCall = getActiveCall()
        if (activeCall != null) {
            val canMerge = can(activeCall, Call.Details.CAPABILITY_MERGE_CONFERENCE)
            val canSwap = can(activeCall, Call.Details.CAPABILITY_SWAP_CONFERENCE)

            // (2) Attempt actions on conference calls
            if (canMerge) {
                idOf(activeCall)?.let { merge(it) }
                return true
            } else if (canSwap) {
                idOf(activeCall)?.let { swap(it) }
                return true
            }
        }

        /** BACKGROUND CALL */
        val heldCall = getBackgroundCall()
        if (heldCall != null) {
            // We have a hold call so presumeable it will always support HOLD...but
            // there is no harm in double checking.
            val canHold = can(heldCall, Call.Details.CAPABILITY_HOLD)

            // (4) unhold call
            if (heldCall.details.state == Call.STATE_HOLDING && canHold) {
                heldCall.unhold()
                return true
            }
        }

        // Always consume hard keys
        return true
    }

    /**
     * DialerCall#can: the call's capabilities hold [capabilities]; merging counts as possible with a call to merge
     * with (not one in real-time text) even without its capability.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#can
     */
    private fun can(telecomCall: Call, capabilities: Int): Boolean {
        var capabilities = capabilities
        val supportedCapabilities = telecomCall.details.callCapabilities

        if ((capabilities and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0) {
            var hasConferenceableCall = false
            // RTT call is not conferenceable, it's a bug (a bug) in Telecom and we work around it
            // here before it's fixed in Telecom.
            for (call in telecomCall.conferenceableCalls) {
                if (!call.isRttActive) {
                    hasConferenceableCall = true
                    break
                }
            }
            // We allow you to merge if the capabilities allow it or if it is a call with
            // conferenceable calls.
            if (!hasConferenceableCall &&
                ((Call.Details.CAPABILITY_MERGE_CONFERENCE and supportedCapabilities) == 0)
            ) {
                // Cannot merge calls if there are no calls to merge with.
                return false
            }
            capabilities = capabilities and Call.Details.CAPABILITY_MERGE_CONFERENCE.inv()
        }
        return (capabilities == (capabilities and supportedCapabilities))
    }

    fun add(call: Call) {
        setUp()
        val id = ids.incrementAndGet()
        calls[id] = call
        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                // The call ended: its waiting digits go with it, as PostCharDialogActivity#onDisconnect closes the
                // question of the call that disconnected.
                if (state == Call.STATE_DISCONNECTED) postDialWaits.remove(id)
                publish()
                if (state == Call.STATE_SELECT_PHONE_ACCOUNT) showPhoneAccountSelectionDialog(id, call)
                if (state == Call.STATE_DISCONNECTED) {
                    showDialogOrToastForDisconnectedCall(id, call)
                    onDisconnect(call)
                }
            }
            // A wait ";" reached: Telecom holds the rest of the digits until postDialContinue, which the call screen
            // asks the user for. LineageOS InCallUI's InCallPresenter takes Telecom's Call.Callback#onPostDialWait to
            // its onPostDialCharWait (Apache-2.0); the DialerCall lookup is the id this callback was made for.
            // https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/telecomm/java/android/telecom/Call.java#L1369-L1378
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/InCallPresenter.java#L123-L136
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/PostCharDialogActivity.java#onDisconnect
            // not ported: onDisconnect (its finish() is the STATE_DISCONNECTED line of onStateChanged above)
            override fun onPostDialWait(call: Call, remainingPostDialSequence: String) =
                onPostDialCharWait(id, remainingPostDialSequence)
            override fun onDetailsChanged(call: Call, details: Call.Details) = publish()
            override fun onChildrenChanged(call: Call, children: List<Call>) = publish()
            override fun onParentChanged(call: Call, parent: Call?) = publish()
            override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) = publish()
            override fun onCannedTextResponsesLoaded(call: Call, cannedTextResponses: List<String>) = publish()
            // A screen effect the other side sent over the messaging app's encrypted line; or the network saying the
            // call was forwarded, which sets isCallForwarded and updates, as DialerCall's onConnectionEvent does.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L341-L344
            // The Wi-Fi events as DialerCall's onConnectionEvent takes them: a video call moved to mobile data or to
            // Wi-Fi, a move to Wi-Fi that failed, an international number called over Wi-Fi calling.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#onConnectionEvent
            // not ported: EVENT_CALL_MERGE_FAILED, EVENT_CALL_REMOTELY_HELD, EVENT_CALL_REMOTELY_UNHELD, EVENT_MERGE_START,
            // EVENT_MERGE_COMPLETE (publish reads the call again at each change; not this point's)
            override fun onConnectionEvent(call: Call, event: String, extras: android.os.Bundle?) {
                when (event) {
                    EVENT_HANDOVER_VIDEO_FROM_WIFI_TO_LTE -> notifyWiFiToLteHandover(id)
                    EVENT_HANDOVER_VIDEO_FROM_LTE_TO_WIFI -> onLteToWifiHandover(id)
                    EVENT_HANDOVER_TO_WIFI_FAILED -> notifyHandoverToWifiFailed(id)
                    EVENT_NOTIFY_INTERNATIONAL_CALL_ON_WFC -> notifyInternationalCallOnWifi(id)
                    EVENT_CALL_FORWARDED -> {
                        forwardedCalls.add(id)
                        publish()
                    }
                    EVENT_EFFECT -> {
                        val kind = extras?.getString(EXTRA_EFFECT)?.let { name -> EFFECTS.firstOrNull { it.name == name } } ?: return
                        _effects.tryEmit(id to kind)
                    }
                }
            }
        }
        callbacks[id] = callback
        call.registerCallback(callback)
        publish()
        if (call.details.state == Call.STATE_SELECT_PHONE_ACCOUNT) showPhoneAccountSelectionDialog(id, call)

        // Every call but an incoming one tells the launcher its contact's shortcut was used, as LineageOS InCallUI's
        // CallList#onCallAdded does (Apache-2.0); DialerCall's INCOMING is Telecom's STATE_RINGING.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#L141-L144
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L384-L408
        // not ported: translateState (only its STATE_RINGING to INCOMING case decides here)
        if (call.details.state != Call.STATE_RINGING) {
            // Only report outgoing calls
            ShortcutUsageReporter.onOutgoingCallAdded(context, getNumber(call))
        }
    }

    /**
     * The phone number which the call is currently connected to, or null if the number is not available: LineageOS
     * Dialer's TelecomCallUtil#getNumber (Apache-2.0), the gateway's original address first.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomCallUtil.java#getNumber
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomCallUtil.java#getHandle
     */
    private fun getNumber(call: Call?): String? {
        if (call == null) {
            return null
        }
        if (call.details.gatewayInfo != null) {
            return call.details.gatewayInfo.originalAddress.schemeSpecificPart
        }
        val handle = getHandle(call)
        return handle?.schemeSpecificPart
    }

    private fun getHandle(call: Call?): Uri? = call?.details?.handle

    /**
     * Called when a call becomes disconnected: InCallPresenter#onDisconnect, its PostCall part. No live call left, the
     * call not incoming (DialerCall's logState.isIncoming, set when the call was ever INCOMING: Telecom's own
     * callDirection), not a secret code, not the voicemail number. PostCall gets the number of the Telecom call's
     * handle, the real one even when CallInfo shows a helpline's as "Unknown" (PostCall tests it as sensitive itself);
     * a number not shown to the user (restricted, unknown, payphone) is none, so it never prompts.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onDisconnect
     * not ported: showDialogOrToastForDisconnectedCall (ported on its own in this class, called first as the model's)
     * not ported: onCallListChange (publish runs on every state change)
     * not ported: dismissKeyguard (the call screen's own window flags)
     * An emergency call's end is recorded (EmergencyCallUtil), so Screening lets every call through for two days.
     */
    private fun onDisconnect(call: Call) {
        if (DialerInCallService.isEmergencyCall(context.getSystemService(TelephonyManager::class.java), call)) {
            EmergencyCallUtil.recordLastEmergencyCallTime(context)
        }

        if (!hasLiveCall() &&
            call.details.callDirection != Call.Details.DIRECTION_INCOMING &&
            !isSecretCode(getNumber(call)) &&
            !isVoiceMailNumber(call)
        ) {
            val number = getNumber(call)?.takeIf { call.details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED }
            PostCall.onCallDisconnected(number, call.details.connectTimeMillis)
        }
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#isSecretCode
    private fun isSecretCode(number: String?): Boolean {
        return number != null &&
            (number.length <= 8 || number.startsWith("*#*#") || number.endsWith("#*#*"))
    }

    /**
     * Instruct the in-call activity to show an error dialog or toast for a disconnected call: InCallPresenter's
     * showDialogOrToastForDisconnectedCall, with InCallActivity's own steps (no dialog, nothing; the dialog in place of
     * any open one; the screen not visible, the toast). The call screen is "started" and "visible" while it shows
     * (screenShown, its onStart and onStop). The cause set for missing accounts is the message's, the Telecom call keeps
     * its own.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#showDialogOrToastForDisconnectedCall
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#setDisconnectCauseForMissingAccounts
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogOrToastForDisconnectedCall
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogActivity.java#onDisconnect
     * not ported: the LogUtil line and isFinishing (the call screen is drawn from this state), the InCallUiLock (the
     * ended call is kept while its dialog is open: remove's pendingDisconnectCalls)
     * A self-managed call (PROPERTY_SELF_MANAGED) gets no dialog and no toast: the model's InCallUI never sees one,
     * this app does (INCLUDE_SELF_MANAGED_CALLS), and its cause's words are the calling app's own text; that app tells
     * its user itself.
     */
    internal fun showDialogOrToastForDisconnectedCall(id: Int, call: Call) {
        onDisconnect(id)
        if (call.details.state != Call.STATE_DISCONNECTED) {
            return
        }
        if (call.details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)) {
            return
        }

        // For newly disconnected calls, we may want to show a dialog on specific error conditions
        var disconnectCause = call.details.disconnectCause ?: DisconnectCause(DisconnectCause.UNKNOWN)
        if (call.details.accountHandle == null && !call.details.hasProperty(Call.Details.PROPERTY_CONFERENCE)) {
            disconnectCause = setDisconnectCauseForMissingAccounts(call) ?: disconnectCause
        }

        val disconnectMessage = DisconnectMessage(
            context,
            DisconnectedCall(disconnectCause, getNumber(call), call.details.accountHandle)
        )
        if (screenShown.value) {
            val dialog = disconnectMessage.dialog ?: return
            _dialog.value = CallDialog.Disconnect(id, dialog)
        } else {
            val message = disconnectMessage.toastMessage
            if (message != null) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // The international call warning goes with its call, as InternationalCallOnWifiDialogActivity#onDisconnect finishes.
    private fun onDisconnect(id: Int) {
        if ((_dialog.value as? CallDialog.InternationalCallOnWifi)?.callId == id) {
            _dialog.value = null
        }
    }

    private fun setDisconnectCauseForMissingAccounts(call: Call): DisconnectCause? {
        // Initialize the extras bundle to avoid NPE
        val extras = call.details.intentExtras ?: Bundle()

        val phoneAccountSuggestions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArrayList(Call.EXTRA_SUGGESTED_PHONE_ACCOUNTS, android.telecom.PhoneAccountSuggestion::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArrayList<android.telecom.PhoneAccountSuggestion>(Call.EXTRA_SUGGESTED_PHONE_ACCOUNTS)
        }

        if (phoneAccountSuggestions == null || phoneAccountSuggestions.isEmpty()) {
            val scheme = call.details.handle?.scheme
            val errorMsg = if (android.telecom.PhoneAccount.SCHEME_TEL == scheme) {
                context.getString(R.string.callFailed_simError)
            } else {
                context.getString(R.string.incall_error_supp_service_unknown)
            }
            return DisconnectCause(DisconnectCause.ERROR, null, errorMsg, errorMsg)
        }
        return null
    }

    /**
     * The Wi-Fi events of DialerCall's onConnectionEvent, each as DialerCall hands it on and InCallPresenter takes it:
     * a video call moved to Wi-Fi, a toast once a call (onLteToWifiHandover); moved to mobile data, a toast once a call
     * (onWiFiToLteHandover); a move to Wi-Fi failed, the dialog over the call screen unless the user said "Do not show
     * this again" for this call, else a short toast (onHandoverToWifiFailed, InCallActivity's
     * showDialogOrToastForWifiHandoverFailure); an international number over Wi-Fi calling, the warning unless the user
     * turned it off (onInternationalCallOnWifi).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#onLteToWifiHandover
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#notifyWiFiToLteHandover
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#notifyHandoverToWifiFailed
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#notifyInternationalCallOnWifi
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#showWifiHandoverAlertAsToast
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#setDoNotShowDialogForHandoffToWifiFailure
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onWiFiToLteHandover
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onHandoverToWifiFailed
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onInternationalCallOnWifi
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogOrToastForWifiHandoverFailure
     * not ported: the listeners' loop (CallList's DialerCallListenerImpl: one store, called straight), the LogUtil
     * lines, the dialog's builder (CallDialogs.kt), InternationalCallOnWifiDialogActivity (the warning waits in this
     * state until the call screen shows)
     */
    private fun onLteToWifiHandover(id: Int) {
        if (id in hasShownLteToWiFiHandoverToast) {
            return
        }

        Toast.makeText(context, R.string.video_call_lte_to_wifi_handover_toast, Toast.LENGTH_LONG).show()
        hasShownLteToWiFiHandoverToast.add(id)
    }

    private fun notifyWiFiToLteHandover(id: Int) = onWiFiToLteHandover(id)

    private fun notifyHandoverToWifiFailed(id: Int) = onHandoverToWifiFailed(id)

    private fun notifyInternationalCallOnWifi(id: Int) = onInternationalCallOnWifi(id)

    private fun onWiFiToLteHandover(id: Int) {
        if (id in hasShownWiFiToLteHandoverToast) {
            return
        }

        Toast.makeText(context, R.string.video_call_wifi_to_lte_handover_toast, Toast.LENGTH_LONG).show()
        hasShownWiFiToLteHandoverToast.add(id)
    }

    internal fun onHandoverToWifiFailed(id: Int) {
        if (screenShown.value) {
            showDialogOrToastForWifiHandoverFailure(id)
        } else {
            Toast.makeText(context, R.string.video_call_lte_to_wifi_failed_message, Toast.LENGTH_SHORT).show()
        }
    }

    internal fun onInternationalCallOnWifi(id: Int) {
        if (!InternationalCallOnWifi.shouldShow(context, settings)) {
            return
        }

        _dialog.value = CallDialog.InternationalCallOnWifi(id)
    }

    private fun showDialogOrToastForWifiHandoverFailure(id: Int) {
        if (showWifiHandoverAlertAsToast(id)) {
            Toast.makeText(context, R.string.video_call_lte_to_wifi_failed_message, Toast.LENGTH_SHORT).show()
            return
        }

        _dialog.value = CallDialog.HandoverToWifiFailed(id)
    }

    private fun showWifiHandoverAlertAsToast(id: Int): Boolean = id in doNotShowDialogForHandoffToWifiFailure

    fun setDoNotShowDialogForHandoffToWifiFailure(id: Int, bool: Boolean) {
        if (bool) doNotShowDialogForHandoffToWifiFailure.add(id) else doNotShowDialogForHandoffToWifiFailure.remove(id)
    }

    /**
     * The dialog over the call screen closed (InCallActivity's onDialogDismissed): no dialog left, and the ended calls
     * kept for it finished, as CallList's onErrorDialogDismissed and finishDisconnectedCall do; getCallById for the
     * warning's Cancel.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onDialogDismissed
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#onErrorDialogDismissed
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#finishDisconnectedCall
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getCallById
     * not ported: setState(IDLE) and updateCallInMap (the ended call is dropped from the ended map), notifyGenericListeners (publish)
     */
    fun onDialogDismissed() {
        _dialog.value = null
        onErrorDialogDismissed()
    }

    private fun onErrorDialogDismissed() {
        val iterator = pendingDisconnectCalls.iterator()
        while (iterator.hasNext()) {
            val call = iterator.next()
            iterator.remove()
            finishDisconnectedCall(call)
        }
        publish()
    }

    private fun finishDisconnectedCall(call: Int) {
        if (pendingDisconnectCalls.contains(call)) {
            pendingDisconnectCalls.remove(call)
        }
        ended.remove(call)
    }

    fun getCallById(callId: Int): Call? = calls[callId]

    /**
     * DialerCall's isVoiceMailNumber, its updateIsVoiceMailNumber read when the call ends: a voicemail handle, else
     * Telecom asked for the call's account (TelecomUtil's cache, which returns false without READ_PHONE_STATE).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#updateIsVoiceMailNumber
     * not ported: updateIsVoiceMailNumber (its body is here, read once when the call ends, no field kept)
     */
    private fun isVoiceMailNumber(call: Call): Boolean {
        if (getHandle(call) != null && android.telecom.PhoneAccount.SCHEME_VOICEMAIL == getHandle(call)?.scheme) {
            return true
        }
        val number = getNumber(call) ?: return false
        return com.yaz.dialer.data.calllog.TelecomUtil.isVoicemailNumber(context, call.details.accountHandle, number)
    }

    // CallList's live call test: the first call ringing, connecting, dialing or active, never one disconnecting or
    // disconnected. DialerCallState's CONNECTING is Telecom's STATE_CONNECTING.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getFirstCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#hasLiveCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getPendingOutgoingCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getDisconnectedCall
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getDisconnectingCall
    fun getPendingOutgoingCall(): Call? = getFirstCallWithState(Call.STATE_CONNECTING)

    fun getDisconnectedCall(): Call? = getFirstCallWithState(Call.STATE_DISCONNECTED)

    fun getDisconnectingCall(): Call? = getFirstCallWithState(Call.STATE_DISCONNECTING)

    fun getFirstCall(): Call? {
        var result = getIncomingCall()
        if (result == null) {
            result = getPendingOutgoingCall()
        }
        if (result == null) {
            result = getOutgoingCall()
        }
        if (result == null) {
            result = getFirstCallWithState(Call.STATE_ACTIVE)
        }
        if (result == null) {
            result = getDisconnectingCall()
        }
        if (result == null) {
            result = getDisconnectedCall()
        }
        return result
    }

    fun hasLiveCall(): Boolean {
        val call = getFirstCall()
        return call != null && call != getDisconnectingCall() && call != getDisconnectedCall()
    }

    fun remove(call: Call) {
        val id = idOf(call) ?: return
        callbacks.remove(id)?.let(call::unregisterCallback)
        postDialWaits.remove(id)
        // Kept a moment as ended, so the screen can say so instead of
        // vanishing under the user's thumb.
        ended[id] = info(id, call).copy(phase = CallPhase.ENDED)
        lastForwardedNumber.remove(id)
        forwardedCalls.remove(id)
        callSubject.remove(id)
        phoneAccountHandle.remove(id)
        isCallSubjectSupported.remove(id)
        sensitiveNumbers.remove(id)
        hasShownLteToWiFiHandoverToast.remove(id)
        hasShownWiFiToLteHandoverToast.remove(id)
        doNotShowDialogForHandoffToWifiFailure.remove(id)
        hasShownAppear.removeAll { it.first == id }
        accountAsked.remove(id)
        selectPhoneAccountDialogOptions.remove(id)
        preferredAccountRecorder.remove(id)
        calls.remove(id)
        publish()
        // The last call gone: Telecom unbinds, InCallServiceImpl#onUnbind tears the presenter down.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#tearDown
        if (calls.isEmpty()) tearDown()
        // CallList#onUpdateCall: a DISCONNECTED call stays getDelayForDisconnect before finishDisconnectedCall; a dead
        // one (any other state at removal) leaves at once.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getDelayForDisconnect
        val state = call.details.state
        val delayMs = if (state == Call.STATE_DISCONNECTED) {
            getDelayForDisconnect(state, (call.details.disconnectCause ?: DisconnectCause(DisconnectCause.UNKNOWN)).code)
        } else {
            0
        }
        scope.launch {
            delay(delayMs.toLong())
            // Its disconnect dialog still open: the ended call waits in pendingDisconnectCalls until it closes
            // (onErrorDialogDismissed), so the call screen stays under the dialog as InCallUiLock keeps InCallActivity.
            if ((_dialog.value as? CallDialog.Disconnect)?.callId == id) {
                pendingDisconnectCalls.add(id)
                return@launch
            }
            ended.remove(id)
            publish()
        }
    }

    fun setAudio(muted: Boolean, route: AudioRoute?, routes: List<AudioRoute>) {
        _state.update { it.copy(muted = muted, route = route, routes = routes) }
    }

    /**
     * Answered with [videoState], by default as it was offered: a video call stays a video call. LineageOS InCallUI's
     * DialerCall#answer (Apache-2.0): answer(int) hands the video state to Telecom, answer() takes the call's own.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#answer
     * Its LogUtil line is left out: the app logs nothing of a call.
     */
    fun answer(id: Int, videoState: Int = calls[id]?.details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY) = calls[id]?.let { telecomCall ->
        answeredHere.add(id)
        telecomCall.answer(videoState)
        publish()
    }

    /**
     * The answer screen's choice, as LineageOS InCallUI's AnswerScreenPresenter#onAnswerCallback (Apache-2.0) answers
     * the call its AnswerFragment#acceptCallByUser accepted: as audio, VideoProfile.STATE_AUDIO_ONLY, or as offered.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/AnswerScreenPresenter.java#onAnswerCallback
     * not ported: acceptVideoRequestAsAudio, acceptVideoRequest (its video upgrade request branch: CallInfo carries no
     * upgrade request, the call screen offers no Video yet)
     */
    fun onAnswerCallback(id: Int, answerVideoAsAudio: Boolean) {
        if (answerVideoAsAudio) {
            answer(id, VideoProfile.STATE_AUDIO_ONLY)
        } else {
            answer(id)
        }
    }

    /**
     * A second call rings during one: the first is hung up, and the new one
     * answered once it has gone, so Telecom does not hold it on the way.
     */
    fun endAndAnswer(id: Int) {
        val others = calls.filter { (other, call) -> other != id && call.parent == null && call.details.state != Call.STATE_RINGING }
        others.values.forEach { it.disconnect() }
        scope.launch {
            val until = System.currentTimeMillis() + 2_000
            while (others.keys.any { it in calls } && System.currentTimeMillis() < until) delay(50)
            calls[id]?.let {
                answeredHere.add(id)
                it.answer(0)
                publish()
            }
        }
    }
    fun decline(id: Int) = calls[id]?.reject(false, null)

    /** Declines and sends [text] to the caller; Telecom sends it, no SMS access needed here. */
    fun reply(id: Int, text: String) = calls[id]?.reject(true, text)

    /** Stops the ringing without answering: the call goes on until the caller gives up or voicemail takes it. */
    // MODIFY_PHONE_STATE is not declared: Telecom lets the default dialer make this call (TelecomManager's documentation).
    @android.annotation.SuppressLint("MissingPermission")
    fun silence() {
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#silenceRinger
        runCatching {
            try {
                context.getSystemService(TelecomManager::class.java).silenceRinger()
            } catch (e: SecurityException) {
                android.util.Log.w("CallStore", "TelecomManager.silenceRinger called without permission.")
            }
        }
        _silenced.value = true
    }

    private val _silenced = MutableStateFlow(false)
    val silenced: StateFlow<Boolean> = _silenced.asStateFlow()
    /**
     * The user's own Hang up, from the call screen, the island, a conference's participant and the notification:
     * CallCardPresenter#onEndCallClicked, the call disconnected and PostCall told the user pressed it.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallCardPresenter.java#onEndCallClicked
     */
    fun hangUp(id: Int) {
        calls[id]?.disconnect()
        PostCall.onDisconnectPressed()
    }
    fun hold(id: Int, on: Boolean) = calls[id]?.let { if (on) it.hold() else it.unhold() }

    /** A video call's channel to the line that carries it, for its pictures and camera. */
    fun videoCall(id: Int): android.telecom.InCallService.VideoCall? = calls[id]?.videoCall

    /** Screen effects to play over a video call: the user's own and the other side's. */
    private val _effects = kotlinx.coroutines.flow.MutableSharedFlow<Pair<Int, com.yaz.dialer.ui.effects.ScreenKind>>(extraBufferCapacity = 4)
    val effects: kotlinx.coroutines.flow.SharedFlow<Pair<Int, com.yaz.dialer.ui.effects.ScreenKind>> = _effects

    /** Plays [kind] here and sends it to the other side, through the line (SMS) that carries the call. */
    fun effect(id: Int, kind: com.yaz.dialer.ui.effects.ScreenKind) {
        _effects.tryEmit(id to kind)
        runCatching { calls[id]?.sendCallEvent(EVENT_EFFECT, android.os.Bundle().apply { putString(EXTRA_EFFECT, kind.name) }) }
    }

    /** The camera of a video call: on or off, front or back. */
    data class Camera(val on: Boolean = true, val front: Boolean = true)
    private val _camera = MutableStateFlow(Camera())
    val camera: StateFlow<Camera> = _camera.asStateFlow()

    fun camera(id: Int, choice: Camera) {
        _camera.value = choice
        val cameraId = if (!choice.on) null else cameraIdFacing(choice.front)
        runCatching { videoCall(id)?.setCamera(cameraId) }
    }

    private fun cameraIdFacing(front: Boolean): String? = runCatching {
        val cm = context.getSystemService(android.hardware.camera2.CameraManager::class.java)
        val want = if (front) android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT else android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
        cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) == want }
            ?: cm.cameraIdList.firstOrNull()
    }.getOrNull()
    fun mute(on: Boolean) = controls?.applyMute(on)
    fun route(route: AudioRoute) = controls?.applyRoute(route)
    /** The SIM tapped in the chooser, [setDefault] its "Remember this choice" (SelectPhoneAccountListener's result). */
    fun chooseSim(id: Int, sim: SimChoice, setDefault: Boolean = false) = onPhoneAccountSelected(sim.handle, setDefault, id)

    /**
     * A call waiting for its account (Telecom's STATE_SELECT_PHONE_ACCOUNT, the model's getWaitingForAccountCall): the
     * worker asked off the main thread with the accounts Telecom offers; a SIM it selects is used at once, silently,
     * else the chooser shows with its options and the call keeps its PreferredAccountRecorder. Asked once per call.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L337-L395
     * not ported: EXTRA_SUGGESTED_PHONE_ACCOUNTS, PhoneAccountSuggestion (the candidates are the accounts Telecom offers, AVAILABLE_PHONE_ACCOUNTS, as the chooser has them, simsOffered)
     * not ported: isVisible, SelectPhoneAccountDialogFragment, newInstance, setCallId, getSupportFragmentManager, SELECT_ACCOUNT_FRAGMENT (the chooser is the call screen's own panel, drawn from the state)
     * not ported: preferredAccountWorkerResultListener, ListenableFuture, throwable, RuntimeException (a coroutine; the worker's queries are guarded, an answer always comes)
     * not ported: PreferredSimComponent (the worker is made here, with the store Koin gives)
     */
    private fun showPhoneAccountSelectionDialog(id: Int, waitingForAccountCall: Call) {
        if (!accountAsked.add(id)) {
            return
        }
        val details = waitingForAccountCall.details
        // A hidden number is never remembered: no number for the worker.
        val number = getNumber(waitingForAccountCall).takeIf { details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED }
        val phoneAccountHandles = simsOffered(details)
        // The calls' accounts read here, on the main thread where the calls live, for the worker's background run.
        val activeCalls = getActiveCalls()
        val preferredAccountWorker = PreferredAccountWorker(context, preferredSims) { activeCalls }
        scope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                preferredAccountWorker.doInBackground(number, phoneAccountHandles)
            }
            if (calls[id] !== waitingForAccountCall || waitingForAccountCall.details.state != Call.STATE_SELECT_PHONE_ACCOUNT) {
                return@launch
            }
            if (result.selectedPhoneAccountHandle != null) {
                onPhoneAccountSelected(result.selectedPhoneAccountHandle, false, id)
                return@launch
            }

            preferredAccountRecorder[id] = PreferredAccountRecorder(result.dataId)
            selectPhoneAccountDialogOptions[id] = result.dialogOptions ?: preferredAccountWorker.createDialogOptionsBuilder(phoneAccountHandles, null)
            publish()
        }
    }

    /**
     * The chooser's answer, InCallActivity's SelectPhoneAccountListener#onPhoneAccountSelected: the account given to
     * Telecom for the call, then the call's recorder told, which writes it off the main thread when it was ticked.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L1595-L1629
     * not ported: onDialogDismissed (the chooser's Cancel is the call screen's hangUp, which disconnects the call as it does)
     * not ported: TAG, LogUtil, appContext, getCallById (the app logs nothing of a call; the call is found by its id here)
     */
    private fun onPhoneAccountSelected(selectedAccountHandle: PhoneAccountHandle, setDefault: Boolean, callId: Int) {
        val call = calls[callId]

        if (call != null) {
            call.phoneAccountSelected(selectedAccountHandle, false)
            val recorder = preferredAccountRecorder.remove(callId)
            if (recorder != null) {
                scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    recorder.record(preferredSims, selectedAccountHandle, setDefault)
                }
            }
        }
    }

    /**
     * The accounts of the calls going on, as ActiveCallsCallListListener#onCallListChange gives them to ActiveCalls:
     * each call not disconnected that has an account.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ActiveCallsCallListListener.java#onCallListChange
     * not ported: onCallListChange (its loop is this function, asked when the worker needs the list rather than at each change)
     * not ported: onIncomingCall, onUpgradeToVideo, onSessionModificationStateChange, onDisconnect, onWiFiToLteHandover, onHandoverToWifiFailed, onInternationalCallOnWifi (empty in the model)
     * not ported: ActiveCallInfo, ActiveCallsComponent, setActiveCalls (the worker asks this list itself)
     */
    private fun getActiveCalls(): List<PhoneAccountHandle> {
        val activeCalls = ArrayList<PhoneAccountHandle>()
        for (call in calls.values.toList()) {
            val accountHandle = call.details.accountHandle
            if (call.details.state != Call.STATE_DISCONNECTED && accountHandle != null) {
                activeCalls.add(accountHandle)
            }
        }
        return activeCalls
    }

    /**
     * A call's wait ";" reached, as LineageOS InCallUI's InCallPresenter#onPostDialCharWait (Apache-2.0): the digits
     * kept in the call's state, which the call screen asks about. LineageOS opens PostCharDialogActivity when its call
     * screen is not in front; here the digits wait in the state until the call screen shows.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/InCallPresenter.java#onPostDialCharWait
     */
    private fun onPostDialCharWait(callId: Int, chars: String) {
        postDialWaits[callId] = chars
        publish()
    }

    /**
     * The user's answer to a wait, as LineageOS InCallUI's TelecomAdapter#postDialContinue (Apache-2.0): the call found
     * by its id, Telecom told to send the rest of the digits or to drop them; the question goes with the answer.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/call/TelecomAdapter.java#postDialContinue
     */
    fun postDialContinue(callId: Int, proceed: Boolean) {
        val call = calls[callId] ?: return
        postDialWaits.remove(callId)
        call.postDialContinue(proceed)
        publish()
    }

    /** Takes one person out of the conference to talk to them alone; the others wait on hold. */
    fun split(id: Int) = calls[id]?.splitFromConference()

    /**
     * InCallPresenter#addCallClicked (Apache-2.0): Add call taken once while the call screen shows ("add call button
     * should only be clicked once during InCallActivity shows"), the current call muted automatically unless it already
     * was, then the dialer brought up (TelecomAdapter#addCall, here [addCall]); refreshMuteState, when the screen shows
     * again (CallActivity's onStart, the model's onUiShowing), gives the call its voice back and clears the guard.
     * Merge and Swap take the same guard (mergeClicked, swapClicked), cleared when the calls' state changes (publish).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#addCallClicked
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#refreshMuteState
     * not ported: LogUtil (platform: the app logs nothing of a call)
     */
    private var addCallClicked = false
    private var automaticallyMutedByAddCall = false
    private var mergeClicked = false
    private var swapClicked = false

    fun addCallClicked(context: Context) {
        if (addCallClicked) {
            // Since clicking add call button brings user to MainActivity and coming back refreshes mute
            // state, add call button should only be clicked once during InCallActivity shows.
            return
        }
        addCallClicked = true
        if (!_state.value.muted) {
            // Automatically mute the current call
            mute(true)
            automaticallyMutedByAddCall = true
        }
        com.yaz.dialer.feature.call.addCall(context)
    }

    /** Refresh mute state after call UI resuming from add call screen. */
    fun refreshMuteState() {
        if (!addCallClicked) {
            return
        }
        if (automaticallyMutedByAddCall) {
            // Restore the previous mute state
            mute(false)
            automaticallyMutedByAddCall = false
        }
        addCallClicked = false
    }

    /** Joins the live call with the other one into a conference; taken once until the calls' state changes. */
    fun merge(id: Int) {
        if (mergeClicked) return
        val call = calls[id] ?: return
        mergeClicked = true
        val other = call.conferenceableCalls.firstOrNull()
        if (other != null) call.conference(other) else call.mergeConference()
    }

    /** Puts the live call on hold and takes the held one back; taken once until the calls' state changes. */
    fun swap(id: Int) {
        if (swapClicked) return
        val call = calls[id] ?: return
        swapClicked = true
        if (call.details.can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) {
            call.swapConference()
            return
        }
        // Holding the live call lets Telecom bring the other one back.
        val held = calls.entries.firstOrNull { it.key != id && it.value.details.state == Call.STATE_HOLDING }
        if (held != null) held.value.unhold() else call.hold()
    }

    private fun idOf(call: Call): Int? = calls.entries.firstOrNull { it.value == call }?.key

    private fun publish() {
        // The calls' state changed: Merge and Swap may be taken again (addCallClicked's guard, above).
        mergeClicked = false
        swapClicked = false
        // An answered call stops being "connecting" once it leaves Telecom's ringing state or goes away.
        answeredHere.retainAll { calls[it]?.details?.state == Call.STATE_RINGING }
        // A call inside a conference is shown as the conference, not alone.
        val live = calls.filter { it.value.parent == null }.map { (id, call) -> info(id, call) }
        _state.update { it.copy(calls = live + ended.values.sortedBy(CallInfo::id)) }
        if (live.none { it.phase == CallPhase.RINGING }) _silenced.value = false
        // notify listeners of new state, as InCallPresenter#onCallListChange does (the vibrations, Do Not Disturb,
        // the in-call keypad's call).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#L659-L665
        for (listener in listeners) {
            listener.onStateChange(this)
        }
    }

    /**
     * Verifies the call's extras: a bug in the Telephony service can corrupt the bundle, and a
     * IllegalArgumentException is then thrown under Bundle#containsKey, caught here.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#areCallExtrasCorrupted
     */
    private fun areCallExtrasCorrupted(callExtras: Bundle): Boolean {
        return try {
            callExtras.containsKey(Connection.EXTRA_CHILD_ADDRESS)
            false
        } catch (e: IllegalArgumentException) {
            true
        }
    }

    /**
     * Reads the call's last forwarded number and its call subject from its extras, as DialerCall#updateFromCallExtras:
     * the last forwarded number comes in as an array of strings, the last item chosen, and arrives independently of
     * when the call is set up; the call subject is present in the extras at the start of the call. Its listeners'
     * notice is the publish() that reads the call again through info(), at each change of the call's details.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#updateFromCallExtras
     * not ported: childNumber, onDialerCallChildNumberChange (the child address: CallInfo carries none, no screen shows it)
     * not ported: onDialerCallLastForwardedNumberChange (publish() tells every listener)
     * The subject is kept cut to the account's limit, CallSubjectDialog's loadConfiguration (the account's
     * EXTRA_CALL_SUBJECT_MAX_LENGTH, else CALL_SUBJECT_LIMIT): the model keeps it whole, this app also sees the
     * self-managed calls of other apps.
     */
    private fun updateFromCallExtras(id: Int, callExtras: Bundle?, phoneAccountHandle: PhoneAccountHandle?) {
        if (callExtras == null || areCallExtrasCorrupted(callExtras)) {
            // If the bundle is corrupted, abandon information update: not critical for the dialer to function.
            return
        }
        if (callExtras.containsKey(Connection.EXTRA_LAST_FORWARDED_NUMBER)) {
            val lastForwardedNumbers = callExtras.getStringArrayList(Connection.EXTRA_LAST_FORWARDED_NUMBER)
            if (lastForwardedNumbers != null) {
                var lastForwardedNumber: String? = null
                if (!lastForwardedNumbers.isEmpty()) {
                    lastForwardedNumber = lastForwardedNumbers[lastForwardedNumbers.size - 1]
                }
                if (lastForwardedNumber != this.lastForwardedNumber[id]) {
                    this.lastForwardedNumber[id] = lastForwardedNumber
                }
            }
        }

        // DialerCall subject is present in the extras at the start of call, so we do not need to notify any other
        // listeners of this.
        if (callExtras.containsKey(Connection.EXTRA_CALL_SUBJECT)) {
            val (limit, _) = com.yaz.dialer.feature.dialpad.CallSubjectDialog.loadConfiguration(context, phoneAccountHandle)
            val callSubject = callExtras.getString(Connection.EXTRA_CALL_SUBJECT)?.let { subject ->
                if (subject.length <= limit) subject else {
                    var end = limit.coerceAtLeast(0)
                    // Never half of a surrogate pair.
                    if (end > 0 && Character.isHighSurrogate(subject[end - 1])) end--
                    subject.substring(0, end)
                }
            }
            if (callSubject != this.callSubject[id]) {
                this.callSubject[id] = callSubject
            }
        }
    }

    /**
     * If the phone account handle of the call is set, caches the capability bit indicating whether the phone account
     * supports call subjects, as DialerCall's update does when the call's account changes.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#L583-L597
     * not ported: cacheCarrierConfiguration, CAPABILITY_SIM_SUBSCRIPTION (the carrier config: nothing here reads it)
     */
    private fun updatePhoneAccountHandle(id: Int, details: Call.Details) {
        val newPhoneAccountHandle = details.accountHandle
        if (phoneAccountHandle[id] != newPhoneAccountHandle || id !in phoneAccountHandle) {
            phoneAccountHandle[id] = newPhoneAccountHandle

            if (newPhoneAccountHandle != null) {
                val phoneAccount = getPhoneAccount(details)
                if (phoneAccount != null) {
                    isCallSubjectSupported[id] = phoneAccount.hasCapabilities(android.telecom.PhoneAccount.CAPABILITY_CALL_SUBJECT)
                }
            }
        }
    }

    /**
     * The call subject, or null if none specified, as received: the model cuts nothing it receives (the call screen
     * bounds its lines, the notification its own).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getCallSubject
     */
    private fun getCallSubject(id: Int): String? {
        return callSubject[id]
    }

    /**
     * @return true if the call's phone account supports call subjects, false otherwise: DialerCall's
     * isCallSubjectSupported, the bit cached by updatePhoneAccountHandle. A self-managed call's account is any app's:
     * only SMS's encrypted line, verified by EncryptedCalls (PROPERTY_SELF_MANAGED and signed as this app), carries a
     * note, its own capability or not.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallSubjectSupported
     */
    private fun isCallSubjectSupported(id: Int, details: Call.Details, encrypted: Boolean): Boolean {
        if (details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)) {
            return encrypted
        }
        return isCallSubjectSupported[id] == true
    }

    /**
     * The last forwarded number for the call, or null if none specified; and whether the network said it was
     * forwarded.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getLastForwardedNumber
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallForwarded
     */
    private fun getLastForwardedNumber(id: Int): String? = lastForwardedNumber[id]

    private fun isCallForwarded(id: Int): Boolean = id in forwardedCalls

    private fun info(id: Int, call: Call): CallInfo {
        val details = call.details
        updateFromCallExtras(id, details.extras, details.accountHandle)
        updatePhoneAccountHandle(id, details)
        val encrypted = EncryptedCalls.isEncrypted(context, call)
        val isCallSubjectSupported = isCallSubjectSupported(id, details, encrypted)
        // Telecom reports a call answered but not yet connected (a self-managed line that calls
        // setActive() only when its media connects) as STATE_RINGING: its ANSWERED state is mapped so
        // (AOSP ParcelableCallUtils.java, https://android.googlesource.com/platform/packages/services/Telecomm/+/refs/heads/main/src/com/android/server/telecom/ParcelableCallUtils.java).
        // Signal shows "Connecting" from accept until the line is up
        // (https://github.com/signalapp/Signal-Android/blob/main/app/src/main/java/org/thoughtcrime/securesms/service/webrtc/CallSetupActionProcessorDelegate.java, handleCallConnected).
        val connecting = details.state == Call.STATE_RINGING && id in answeredHere
        val phase = when (details.state) {
            Call.STATE_SELECT_PHONE_ACCOUNT -> CallPhase.CHOOSE_SIM
            Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> if (connecting) CallPhase.DIALING else CallPhase.RINGING
            Call.STATE_ACTIVE -> CallPhase.ACTIVE
            Call.STATE_HOLDING -> CallPhase.HOLDING
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> CallPhase.ENDED
            else -> CallPhase.DIALING
        }
        // A name that is only the number (a nameless contact: Telecom gives the number as the display name)
        // counts as no name, so the number shows once and the default avatar stands in
        // (LineageOS Dialer, CallCardPresenter.updatePrimaryDisplayInfo: nameIsNumber, Apache-2.0,
        // https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/CallCardPresenter.java).
        val name = (details.contactDisplayName?.toString()?.takeIf { it.isNotBlank() }
            ?: details.callerDisplayName?.takeIf {
                it.isNotBlank() && details.callerDisplayNamePresentation == TelecomManager.PRESENTATION_ALLOWED
            }
            // Kept private in the Contacts app: Telecom does not know it, the Contacts app tells while unlocked.
            ?: details.handle?.takeIf { it.scheme == "tel" && details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED }
                ?.schemeSpecificPart?.let { com.yaz.dialer.core.dial.PrivateNames.cached(it)?.name })
            ?.takeUnless { nameIsNumber(it) }
        val info = CallInfo(
            id = id,
            phase = phase,
            name = if (call.children.isNotEmpty()) "Conference call" else name,
            number = numberOf(details),
            connectedAt = details.connectTimeMillis,
            isConference = call.children.isNotEmpty(),
            canHold = details.can(Call.Details.CAPABILITY_HOLD) || details.can(Call.Details.CAPABILITY_SUPPORT_HOLD),
            canMute = details.can(Call.Details.CAPABILITY_MUTE),
            canMerge = call.conferenceableCalls.isNotEmpty() || details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE),
            canSwap = details.can(Call.Details.CAPABILITY_SWAP_CONFERENCE) || calls.size > 1,
            endedReason = details.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() },
            // The chooser's SIMs once the worker has answered (none while it looks for a remembered one).
            sims = if (phase == CallPhase.CHOOSE_SIM) selectPhoneAccountDialogOptions[id]?.entries.orEmpty() else emptyList(),
            canSetDefault = phase == CallPhase.CHOOSE_SIM && selectPhoneAccountDialogOptions[id]?.canSetDefault == true,
            canReplyByText = phase == CallPhase.RINGING && details.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT),
            replies = call.cannedTextResponses.orEmpty().ifEmpty { DEFAULT_REPLIES },
            outgoing = details.callDirection == Call.Details.DIRECTION_OUTGOING,
            wifi = details.hasProperty(Call.Details.PROPERTY_WIFI),
            hd = details.hasProperty(Call.Details.PROPERTY_HIGH_DEF_AUDIO),
            // CallCardPresenter's isWorkCall and isForwardedNumber; its other test of a work call, the contact's
            // USER_TYPE_WORK, is left out: PhoneBook reads no work profile.
            work = details.hasProperty(Call.Details.PROPERTY_ENTERPRISE_CALL),
            forwarded = !getLastForwardedNumber(id).isNullOrEmpty() || isCallForwarded(id),
            encrypted = encrypted,
            video = android.telecom.VideoProfile.isVideo(details.videoState) && call.videoCall != null,
            videoState = details.videoState,
            isActiveRttCall = call.isRttActive,
            connecting = connecting,
            postDialWait = postDialWaits[id],
            connectionLabel = getConnectionLabel(details),
            // Kept only where it is shown (shownCallSubject): a supporting account and a number shown.
            callSubject = getCallSubject(id).takeIf {
                isCallSubjectSupported && details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED
            },
            isCallSubjectSupported = isCallSubjectSupported,
            numberPresentation = details.handlePresentation,
            subId = details.accountHandle?.let { handle ->
                runCatching {
                    try {
                        context.getSystemService(android.telephony.TelephonyManager::class.java).getSubscriptionId(handle)
                    } catch (e: SecurityException) {
                        null
                    }
                }.getOrNull()
            } ?: -1,
            numberCheck = if (details.callDirection != Call.Details.DIRECTION_INCOMING) NumberCheck.NONE else when (details.callerNumberVerificationStatus) {
                Connection.VERIFICATION_STATUS_PASSED -> NumberCheck.VERIFIED
                Connection.VERIFICATION_STATUS_FAILED -> NumberCheck.FAILED
                else -> NumberCheck.NONE
            },
            participants = call.children.mapNotNull { child ->
                val childId = idOf(child) ?: return@mapNotNull null
                val d = child.details
                Participant(
                    id = childId,
                    // A participant is its own DialerCall in the model, its CallerInfo through the same test.
                    title = if (isSensitiveNumber(childId, getNumber(child))) context.getString(R.string.unknown)
                    else d.contactDisplayName?.toString()?.takeIf { it.isNotBlank() } ?: numberOf(d),
                    canSplit = d.can(Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE),
                    canHangUp = d.can(Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE)
                )
            }
        )
        return modifyPossibleSensitiveNumber(id, info, getNumber(call))
    }

    /**
     * A helpline's number leaves no trace on the call's screens: CallerInfoUtils#modifyPossibleSensitiveNumber, the
     * number replaced by "Unknown" and its presentation made PRESENTATION_UNKNOWN, so the call screen, the island and
     * the notification look nothing up (CallerInfoUtils starts no contact query for a presentation other than allowed;
     * here Telecom's contactDisplayName, its own lookup, and a private name are dropped likewise). The Telecom call is
     * left as it is.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallerInfoUtils.java#modifyPossibleSensitiveNumber
     */
    private fun modifyPossibleSensitiveNumber(id: Int, ci: CallInfo, number: String?): CallInfo {
        if (number == null) {
            return ci
        }
        val isSensitiveNumber = isSensitiveNumber(id, number)
        if (isSensitiveNumber) {
            return ci.copy(
                name = if (ci.isConference) ci.name else null,
                number = context.getString(R.string.unknown),
                numberPresentation = TelecomManager.PRESENTATION_UNKNOWN
            )
        }
        return ci
    }

    /**
     * SensitivePhoneNumbers#isSensitiveNumber with INVALID_SUBSCRIPTION_ID, as CallerInfoUtils asks it, kept per call
     * while its number stays the same.
     */
    private fun isSensitiveNumber(id: Int, number: String?): Boolean {
        if (number == null) {
            return false
        }
        sensitiveNumbers[id]?.let { (checked, isSensitiveNumber) -> if (checked == number) return isSensitiveNumber }
        // A telephony service that fails never takes the call screen down: the number then reads as not sensitive.
        val isSensitiveNumber = runCatching {
            SensitivePhoneNumbers.getInstance(context).isSensitiveNumber(context, number, INVALID_SUBSCRIPTION_ID)
        }.getOrDefault(false)
        sensitiveNumbers[id] = number to isSensitiveNumber
        return isSensitiveNumber
    }

    private fun numberOf(details: Call.Details): String {
        when (details.handlePresentation) {
            TelecomManager.PRESENTATION_RESTRICTED -> return "Private number"
            TelecomManager.PRESENTATION_PAYPHONE -> return "Payphone"
            TelecomManager.PRESENTATION_UNKNOWN -> return "Unknown number"
        }
        val raw = details.handle?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
            ?: details.handle?.let(Uri::toString)
            ?: return "Unknown number"
        return PhoneNumberUtils.formatNumber(raw, countryIso()) ?: raw
    }

    private fun simsOffered(details: Call.Details): List<SimChoice> {
        val handles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            details.extras?.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
        } else {
            @Suppress("DEPRECATION")
            details.extras?.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS)
        }.orEmpty()
        val telecom = context.getSystemService(TelecomManager::class.java)
        return handles.mapIndexed { index, handle ->
            val label = runCatching { telecom.getPhoneAccount(handle)?.label?.toString() }.getOrNull()
            SimChoice(handle, label?.takeIf { it.isNotBlank() } ?: "SIM ${index + 1}")
        }
    }

    /**
     * What the call goes over, as LineageOS InCallUI's CallCardPresenter#getConnectionLabel reads it (Apache-2.0, The
     * Android Open Source Project): nothing without READ_PHONE_STATE; the line's status hint when it has a label; else
     * the call provider's label (DialerCall#getCallProviderLabel: its phone account's label, only when more than one
     * account can call, getPhoneAccount the account of the call's handle).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallCardPresenter.java#getConnectionLabel
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getCallProviderLabel
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getPhoneAccount
     * not ported: hasOutgoingGatewayCall, getGatewayInfo (an outgoing gateway provider's app label: no gateway app
     * places calls through this dialer), the callProviderLabel cache (CallInfo is rebuilt at each change, the label read
     * again), LogUtil (the app logs nothing of a call)
     */
    private fun getConnectionLabel(details: Call.Details): String? {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val statusHints = details.statusHints
        if (statusHints != null && !statusHints.label.isNullOrEmpty()) {
            return statusHints.label.toString()
        }
        return getCallProviderLabel(details).ifEmpty { null }
    }

    private fun getCallProviderLabel(details: Call.Details): String {
        var callProviderLabel: String? = null
        val account = getPhoneAccount(details)
        if (account != null && !account.label.isNullOrEmpty()) {
            val callCapableAccounts = runCatching {
                try {
                    context.getSystemService(TelecomManager::class.java)?.callCapablePhoneAccounts
                } catch (e: SecurityException) {
                    null
                }
            }.getOrNull()
            if (callCapableAccounts != null && callCapableAccounts.size > 1) {
                callProviderLabel = account.label.toString()
            }
        }
        if (callProviderLabel == null) {
            callProviderLabel = ""
        }
        return callProviderLabel
    }

    private fun getPhoneAccount(details: Call.Details): android.telecom.PhoneAccount? {
        val accountHandle = details.accountHandle ?: return null
        return runCatching { context.getSystemService(TelecomManager::class.java)?.getPhoneAccount(accountHandle) }.getOrNull()
    }

    /** The country of the network, else of the phone's language, to format numbers the local way. */
    private fun countryIso(): String =
        context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.takeIf { it.isNotBlank() }?.uppercase()
            ?: Locale.getDefault().country

    private companion object {
        val DEFAULT_REPLIES = listOf(
            "Can't talk now. What's up?",
            "I'll call you right back.",
            "I'll call you later.",
            "Can't talk now. Call me later?"
        )
    }
}

// CallList's timeouts for a disconnected call kept on screen.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#L57-L59
private const val DISCONNECTED_CALL_SHORT_TIMEOUT_MS = 200
private const val DISCONNECTED_CALL_MEDIUM_TIMEOUT_MS = 2000
private const val DISCONNECTED_CALL_LONG_TIMEOUT_MS = 5000

/**
 * How long an ended call stays on screen, by the cause of its disconnection. LineageOS InCallUI's
 * CallList#getDelayForDisconnect (Apache-2.0); it reads the state and cause from its DialerCall, here passed from
 * Telecom's Call.Details.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getDelayForDisconnect
 */
internal fun getDelayForDisconnect(state: Int, cause: Int): Int {
    if (state != Call.STATE_DISCONNECTED) {
        throw IllegalStateException()
    }

    val delay: Int
    when (cause) {
        DisconnectCause.LOCAL ->
            delay = DISCONNECTED_CALL_SHORT_TIMEOUT_MS
        DisconnectCause.REMOTE, DisconnectCause.ERROR ->
            delay = DISCONNECTED_CALL_MEDIUM_TIMEOUT_MS
        DisconnectCause.REJECTED, DisconnectCause.MISSED, DisconnectCause.CANCELED ->
            // no delay for missed/rejected incoming calls and canceled outgoing calls.
            delay = 0
        else ->
            delay = DISCONNECTED_CALL_LONG_TIMEOUT_MS
    }

    return delay
}

/** Between this screen and SMS's encrypted line, through Telecom (YAZ.md). */
private const val EVENT_EFFECT = "com.yaz.call.EFFECT"

/**
 * The network's event for a call forwarded to this phone, the platform's name as TelephonyManagerCompat holds it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/compat/telephony/TelephonyManagerCompat.java#L51
 */
private const val EVENT_CALL_FORWARDED = "android.telephony.event.EVENT_CALL_FORWARDED"

// The Wi-Fi events, the platform's names as TelephonyManagerCompat holds them.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/compat/telephony/TelephonyManagerCompat.java#L37-L50
private const val EVENT_HANDOVER_VIDEO_FROM_WIFI_TO_LTE = "android.telephony.event.EVENT_HANDOVER_VIDEO_FROM_WIFI_TO_LTE"
private const val EVENT_HANDOVER_VIDEO_FROM_LTE_TO_WIFI = "android.telephony.event.EVENT_HANDOVER_VIDEO_FROM_LTE_TO_WIFI"
private const val EVENT_HANDOVER_TO_WIFI_FAILED = "android.telephony.event.EVENT_HANDOVER_TO_WIFI_FAILED"
private const val EVENT_NOTIFY_INTERNATIONAL_CALL_ON_WFC = "android.telephony.event.EVENT_NOTIFY_INTERNATIONAL_CALL_ON_WFC"
private const val EXTRA_EFFECT = "effect"

/** The effects offered in a video call, in the order they are offered. */
val EFFECTS = listOf(
    com.yaz.dialer.ui.effects.ScreenKind.CONFETTI, com.yaz.dialer.ui.effects.ScreenKind.BALLOONS, com.yaz.dialer.ui.effects.ScreenKind.FIREWORKS,
    com.yaz.dialer.ui.effects.ScreenKind.LOVE, com.yaz.dialer.ui.effects.ScreenKind.STARS, com.yaz.dialer.ui.effects.ScreenKind.CELEBRATION,
    com.yaz.dialer.ui.effects.ScreenKind.LASERS
)

/**
 * True when [name] is blank or only a number (no letter but at least one digit, so "620", "06 20" and
 * "+33 6 20" count; an emoji-only name such as a heart is a real name): it is then not a name to show beside the number. LineageOS Dialer (Apache-2.0): CallCardPresenter's
 * `name.equals(number)`, improved to also catch any spelling of the digits; TopRow.shouldShowNumber returns
 * false for it; LetterTileDrawable draws a letter only for a name that starts with one.
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/CallCardPresenter.java
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/incallui/contactgrid/TopRow.java
 * https://github.com/LineageOS/android_packages_apps_Dialer/blob/lineage-23.0/java/com/android/dialer/lettertile/LetterTileDrawable.java
 */
internal fun nameIsNumber(name: String?): Boolean =
    name.isNullOrBlank() || (name.none { it.isLetter() } && name.any { it.isDigit() })
