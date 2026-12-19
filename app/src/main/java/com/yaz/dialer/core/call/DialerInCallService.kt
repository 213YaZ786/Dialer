package com.yaz.dialer.core.call

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import com.yaz.dialer.core.helplines.SensitiveCallLog
import com.yaz.dialer.core.helplines.SensitivePhoneNumbers
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.feature.call.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject

/**
 * Bound by Telecom while there is at least one call, because Dialer is the
 * phone app. It hands the calls to [CallStore], keeps the call notification
 * up as a foreground service so the call outlives any screen, and owns
 * what only it can do: the audio route and the microphone.
 *
 * Audio routes: Android 14 introduced call endpoints, which name each
 * Bluetooth device; older versions only know the route kinds. Both are
 * handled, the newer one when present.
 */
class DialerInCallService : InCallService(), KoinComponent, CallStore.Controls {

    private val store: CallStore by inject()
    private val settings: SettingsStore by inject()
    private lateinit var flip: FlipToSilence
    private lateinit var announcer: CallerAnnouncer
    private lateinit var bypass: BypassRinger
    private var announcedId = -1
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifier: CallNotifier
    private var watching: Job? = null
    private var foreground = false

    private var endpoints: List<CallEndpoint> = emptyList()

    override fun onCreate() {
        super.onCreate()
        // The helplines' list read once off the main thread, before CallStore tests the first call's number on it.
        val app = applicationContext
        DialerExecutor.executeSerial(null) { SensitivePhoneNumbers.getInstance(app).getSensitivePnInfosForMcc(null) }
        // The notification built again once the caller's photo and reference are looked up.
        notifier = CallNotifier(this) { show(store.state.value, store.screenShown.value) }
        store.controls = this
        flip = FlipToSilence(this) { store.silence() }
        announcer = CallerAnnouncer(this)
        bypass = BypassRinger(this)
        // The call screen takes the banner's place.
        watching = scope.launch {
            combine(store.state, store.screenShown) { state, shown -> state to shown }
                .collect { (state, shown) -> show(state, shown) }
        }
        scope.launch {
            combine(store.state, store.silenced) { state, silenced -> state to silenced }
                .collect { (state, silenced) -> ringing(state, silenced) }
        }
    }

    override fun onDestroy() {
        flip.stop()
        announcer.release()
        notifier.clearCache()
        bypass.stop()
        if (store.controls === this) store.controls = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        store.add(call)
        // A call going out, or picked up elsewhere, gets the screen at once.
        // A ringing one goes through the notification's full screen intent,
        // which is how Android wants an incoming call to wake the phone.
        if (call.details.state != Call.STATE_RINGING) openScreen()
    }

    override fun onCallRemoved(call: Call) {
        store.remove(call)
        // A helpline's call leaves no row in the log (Telecom's CallLogManager#okayToLogCall on LineageOS): Android's
        // Telecom writes it, the log's owner takes it out, off the main thread as the missed calls' work below.
        val removedNumber = call.details.handle?.schemeSpecificPart
        val removedAccount = call.details.accountHandle
        val logContext = applicationContext
        DialerExecutor.executeSerial(null) {
            if (!SensitiveCallLog(logContext).okayToLogCall(removedAccount, removedNumber)) {
                SensitiveCallLog.deleteSensitiveCalls(logContext)
            }
        }
        // An encrypted call is logged by Android when its line asks, else written in here. Missed, it is one more notice of
        // the missed calls' group, read back from the log off the main thread.
        if (EncryptedCalls.isEncrypted(this, call) && EncryptedCalls.log(this, call)) {
            val number = call.details.handle?.schemeSpecificPart
            val app = applicationContext
            DialerExecutor.executeSerial(null) {
                MissedCallNotifier.getInstance(app).updateMissedCallNotification(CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT, number)
            }
        }
    }

    private fun openScreen() {
        startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * While a call rings and has not been silenced: the phone listens for
     * being turned face down, and reads out who is calling, once per call.
     */
    private fun ringing(state: CallsState, silenced: Boolean) {
        val call = state.calls.firstOrNull { it.phase == CallPhase.RINGING }
        if (call == null || silenced) {
            flip.stop()
            announcer.stop()
            bypass.stop()
            return
        }
        // Someone whose calls ring through Do not disturb and silent.
        bypass.ring(call.id, call.number)
        val prefs = settings.current
        if (prefs.flipToSilence) flip.start()
        if (announcedId != call.id) {
            announcedId = call.id
            announcer.announce(prefs.announce, call.name, call.number)
        }
    }

    /** One notification follows the calls: incoming, then ongoing, then gone. */
    private fun show(state: CallsState, screenShown: Boolean) {
        val notification = notifier.build(state, screenShown)
        if (notification == null) {
            if (foreground) stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
            return
        }
        startForeground(CallNotifier.NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        foreground = true
    }

    // Audio, Android 14 and later.

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        endpoints = availableEndpoints
        publishEndpoints(current = null)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) = publishEndpoints(callEndpoint)

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMuteStateChanged(isMuted: Boolean) {
        val s = store.state.value
        store.setAudio(isMuted, s.route, s.routes)
    }

    private var currentEndpoint: CallEndpoint? = null

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun publishEndpoints(current: CallEndpoint?) {
        if (current != null) currentEndpoint = current
        val s = store.state.value
        store.setAudio(s.muted, currentEndpoint?.let(::routeOf), endpoints.map(::routeOf))
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun routeOf(endpoint: CallEndpoint): AudioRoute {
        val kind = when (endpoint.endpointType) {
            CallEndpoint.TYPE_EARPIECE -> AudioRoute.Kind.EARPIECE
            CallEndpoint.TYPE_SPEAKER -> AudioRoute.Kind.SPEAKER
            CallEndpoint.TYPE_BLUETOOTH -> AudioRoute.Kind.BLUETOOTH
            CallEndpoint.TYPE_WIRED_HEADSET -> AudioRoute.Kind.WIRED
            else -> AudioRoute.Kind.OTHER
        }
        // A Bluetooth device keeps its own name, the others take a plain one.
        val label = when (kind) {
            AudioRoute.Kind.EARPIECE -> "Phone"
            AudioRoute.Kind.SPEAKER -> "Speaker"
            AudioRoute.Kind.WIRED -> "Wired headset"
            else -> endpoint.endpointName.toString().ifBlank { "Bluetooth" }
        }
        return AudioRoute(kind, label)
    }

    // Audio, Android 12 and 13.

    @Deprecated("Replaced by call endpoints on Android 14, still the only way before it")
    // BLUETOOTH_CONNECT is not declared: the name read throws, is caught and reads as no name.
    @android.annotation.SuppressLint("MissingPermission")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val routes = buildList {
            if (audioState.supportedRouteMask and CallAudioState.ROUTE_EARPIECE != 0) add(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"))
            if (audioState.supportedRouteMask and CallAudioState.ROUTE_WIRED_HEADSET != 0) add(AudioRoute(AudioRoute.Kind.WIRED, "Wired headset"))
            if (audioState.supportedRouteMask and CallAudioState.ROUTE_SPEAKER != 0) add(AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))
            if (audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH != 0) {
                add(AudioRoute(AudioRoute.Kind.BLUETOOTH, audioState.activeBluetoothDevice?.let { device ->
                    // BLUETOOTH_CONNECT checked before the name is read, a refusal reads as no name.
                    if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) return@let null
                    try {
                        device.name
                    } catch (e: SecurityException) {
                        null
                    }
                } ?: "Bluetooth"))
            }
        }
        val current = when (audioState.route) {
            CallAudioState.ROUTE_SPEAKER -> AudioRoute.Kind.SPEAKER
            CallAudioState.ROUTE_BLUETOOTH -> AudioRoute.Kind.BLUETOOTH
            CallAudioState.ROUTE_WIRED_HEADSET -> AudioRoute.Kind.WIRED
            else -> AudioRoute.Kind.EARPIECE
        }
        store.setAudio(audioState.isMuted, routes.firstOrNull { it.kind == current }, routes)
    }

    // Controls for the call screen.

    override fun applyMute(muted: Boolean) = setMuted(muted)

    companion object {
        /**
         * Whether [call] is an emergency call: its handle known to Android as an emergency number. LineageOS Dialer's
         * TelecomCallUtil#isEmergencyCall (Apache-2.0); a phone without telephony, or a failure, answers false.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomCallUtil.java#isEmergencyCall
         * not ported: Assert.isNotNull (platform: Kotlin's non-null type)
         */
        fun isEmergencyCall(telephonyManager: TelephonyManager?, call: Call): Boolean {
            val handle = call.details.handle
            return runCatching {
                telephonyManager?.isEmergencyNumber(if (handle == null) "" else handle.schemeSpecificPart)
            }.getOrNull() == true
        }
    }

    override fun applyRoute(route: AudioRoute) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val target = endpoints.firstOrNull { routeOf(it) == route } ?: return
            requestCallEndpointChange(target, mainExecutor, object : OutcomeReceiver<Void, CallEndpointException> {
                override fun onResult(result: Void?) = Unit
                override fun onError(error: CallEndpointException) = Unit
            })
        } else {
            @Suppress("DEPRECATION")
            setAudioRoute(
                when (route.kind) {
                    AudioRoute.Kind.SPEAKER -> CallAudioState.ROUTE_SPEAKER
                    AudioRoute.Kind.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
                    AudioRoute.Kind.WIRED -> CallAudioState.ROUTE_WIRED_HEADSET
                    else -> CallAudioState.ROUTE_EARPIECE
                }
            )
        }
    }
}
