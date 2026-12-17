/*
 * Copyright (C) 2013 The Android Open Source Project
 * Copyright (C) 2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */
package com.yaz.dialer.core.call

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.DisplayManager.DisplayListener
import android.os.PowerManager
import android.telecom.CallAudioState
import android.view.Display

/**
 * Class manages the proximity sensor for the in-call UI. We enable the proximity sensor while the
 * user in a phone call. The Proximity sensor turns off the touchscreen and display when the user is
 * close to the screen to prevent user's cheek from causing touch events. The class requires special
 * knowledge of the activity and device state to know when the proximity sensor should be enabled
 * and disabled. Most of that state is fed into this class through public methods.
 *
 * LineageOS InCallUI's ProximitySensor (Apache-2.0). The call screen owns it (InCallPresenter does in the model) and
 * feeds it CallStore's state: onStateChange takes the calls (InCallStateListener's), onAudioStateChanged the route
 * (AudioModeListener's); the route kinds are read as CallAudioState's ROUTE_ values, no route yet as the earpiece
 * (AudioModeProvider's first state).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ProximitySensor.java#ProximitySensor
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ProximitySensor.java#updateProximitySensorMode
 * not ported: TAG's LogUtil lines and Trace sections (the app logs nothing of a call)
 */
class ProximitySensor(
    context: Context,
    private val accelerometerListener: AccelerometerListener
) : AccelerometerListener.OrientationListener {

    private val powerManager: PowerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val proximityWakeLock: PowerManager.WakeLock? =
        if (powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            powerManager.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, TAG)
        } else {
            // Device does not support proximity wake lock.
            null
        }
    private val displayListener: ProximityDisplayListener
    private var orientation = AccelerometerListener.ORIENTATION_UNKNOWN
    private var uiShowing = false
    private var isPhoneOffhook = false
    private var dialpadVisible = false
    private var isAttemptingVideoCall = false
    private var isVideoCall = false
    private var isRttCall = false

    // AudioModeProvider's audio state: the route only (no route yet: the earpiece, as its first CallAudioState).
    private var audioRoute = CallAudioState.ROUTE_EARPIECE

    init {
        this.accelerometerListener.setListener(this)

        displayListener = ProximityDisplayListener(context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
        displayListener.register()
    }

    fun tearDown() {
        accelerometerListener.enable(false)
        displayListener.unregister()

        turnOffProximitySensor(true)
    }

    /** Called to identify when the device is laid down flat. */
    override fun orientationChanged(orientation: Int) {
        this.orientation = orientation
        updateProximitySensorMode()
    }

    /** Called to keep track of the overall UI state. */
    fun onStateChange(callList: CallsState) {
        // We ignore incoming state because we do not want to enable proximity
        // sensor during incoming call screen. We check hasLiveCall() because a disconnected call
        // can also put the in-call screen in the INCALL state.
        val isOffhook = isOffhook(callList)

        val activeCall = callList.calls.firstOrNull { it.phase == CallPhase.ACTIVE }
        val isVideoCall = activeCall != null && activeCall.video
        val isRttCall = activeCall != null && activeCall.isActiveRttCall

        if (isOffhook != isPhoneOffhook ||
            this.isVideoCall != isVideoCall ||
            this.isRttCall != isRttCall
        ) {
            isPhoneOffhook = isOffhook
            this.isVideoCall = isVideoCall
            this.isRttCall = isRttCall

            orientation = AccelerometerListener.ORIENTATION_UNKNOWN
            accelerometerListener.enable(isPhoneOffhook)

            updateProximitySensorMode()
        }
    }

    fun onAudioStateChanged(route: AudioRoute?) {
        val audioRoute = routeOf(route)
        if (audioRoute == this.audioRoute) return
        this.audioRoute = audioRoute
        updateProximitySensorMode()
    }

    fun onDialpadVisible(visible: Boolean) {
        dialpadVisible = visible
        updateProximitySensorMode()
    }

    fun setIsAttemptingVideoCall(isAttemptingVideoCall: Boolean) {
        this.isAttemptingVideoCall = isAttemptingVideoCall
        updateProximitySensorMode()
    }

    /** Used to save when the UI goes in and out of the foreground. */
    fun onInCallShowing(showing: Boolean) {
        if (showing) {
            uiShowing = true

            // We only consider the UI not showing for instances where another app took the foreground.
            // If we stopped showing because the screen is off, we still consider that showing.
        } else if (powerManager.isInteractive) {
            uiShowing = false
        }
        updateProximitySensorMode()
    }

    // The accelerometer listens only while the phone is off hook, as onStateChange enables it: the display turning
    // on with no call off hook (a call ringing) leaves it off.
    internal fun onDisplayStateChanged(isDisplayOn: Boolean) {
        accelerometerListener.enable(isDisplayOn && isPhoneOffhook)
    }

    private fun turnOnProximitySensor() {
        if (proximityWakeLock != null) {
            if (!proximityWakeLock.isHeld) {
                // acquiring wake lock, with a safety bound far beyond any real call
                proximityWakeLock.acquire(MAX_CALL_MS)
            }
        }
    }

    private fun turnOffProximitySensor(screenOnImmediately: Boolean) {
        if (proximityWakeLock != null) {
            if (proximityWakeLock.isHeld) {
                val flags = if (screenOnImmediately) 0 else PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY
                proximityWakeLock.release(flags)
            }
        }
    }

    /** Whether the wake lock is held now, for the tests. */
    internal val isHeld: Boolean get() = proximityWakeLock?.isHeld == true

    /**
     * Updates the wake lock used to control proximity sensor behavior, based on the current state of
     * the phone.
     *
     * On devices that have a proximity sensor, to avoid false touches during a call, we hold a
     * PROXIMITY_SCREEN_OFF_WAKE_LOCK wake lock whenever the phone is off hook. (When held, that wake
     * lock causes the screen to turn off automatically when the sensor detects an object close to the
     * screen.)
     *
     * This method is a no-op for devices that don't have a proximity sensor.
     *
     * Proximity wake lock will be released if any of the following conditions are true: the audio
     * is routed through bluetooth, a wired headset, or the speaker; the user requested, received a
     * request for, or is in a video call; or the phone is horizontal while in a call.
     */
    @Synchronized
    private fun updateProximitySensorMode() {
        val mode = ProximityMode(
            audioRoute = audioRoute,
            isAttemptingVideoCall = isAttemptingVideoCall,
            isVideoCall = isVideoCall,
            isRttCall = isRttCall,
            orientation = orientation,
            uiShowing = uiShowing,
            dialpadVisible = dialpadVisible,
            isPhoneOffhook = isPhoneOffhook
        )
        val screenOnImmediately = mode.screenOnImmediately()

        if (mode.turnsOnProximitySensor()) {
            // Phone is in use!  Arrange for the screen to turn off
            // automatically when the sensor detects a close object.
            turnOnProximitySensor()
        } else {
            // Phone is either idle, or ringing.  We don't want any special proximity sensor
            // behavior in either case.
            turnOffProximitySensor(screenOnImmediately)
        }
    }

    /**
     * Implementation of a [DisplayListener] that maintains a binary state: Screen on vs screen
     * off. Used by the proximity sensor manager to decide whether or not it needs to listen to
     * accelerometer events.
     */
    inner class ProximityDisplayListener(private val displayManager: DisplayManager) : DisplayListener {

        private var isDisplayOn = true

        internal fun register() {
            displayManager.registerDisplayListener(this, null)
        }

        internal fun unregister() {
            displayManager.unregisterDisplayListener(this)
        }

        override fun onDisplayRemoved(displayId: Int) {}

        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                val display = displayManager.getDisplay(displayId) ?: return

                val isDisplayOn = display.state != Display.STATE_OFF
                // For call purposes, we assume that as long as the screen is not truly off, it is
                // considered on, even if it is in an unknown or low power idle state.
                if (isDisplayOn != this.isDisplayOn) {
                    this.isDisplayOn = isDisplayOn
                    onDisplayStateChanged(this.isDisplayOn)
                }
            }
        }

        override fun onDisplayAdded(displayId: Int) {}
    }

    /** InCallPresenter's InCallState, the states onStateChange reads. */
    internal enum class InCallState { NO_CALLS, INCOMING, INCALL, WAITING_FOR_ACCOUNT, PENDING_OUTGOING, OUTGOING }

    companion object {
        private const val TAG = "dialer:proximity"

        /** A safety bound on the wake lock, far beyond any real call. */
        private const val MAX_CALL_MS = 6 * 60 * 60 * 1000L

        /** AudioModeProvider's CallAudioState route of the call's sound, from CallStore's route. */
        internal fun routeOf(route: AudioRoute?): Int = when (route?.kind) {
            null, AudioRoute.Kind.EARPIECE -> CallAudioState.ROUTE_EARPIECE
            AudioRoute.Kind.SPEAKER -> CallAudioState.ROUTE_SPEAKER
            AudioRoute.Kind.BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
            AudioRoute.Kind.WIRED -> CallAudioState.ROUTE_WIRED_HEADSET
            AudioRoute.Kind.OTHER -> CallAudioState.ROUTE_STREAMING
        }

        /**
         * InCallPresenter#getPotentialStateFromCallList over CallStore's calls, as CallList's getters read them:
         * Telecom's RINGING is INCOMING (a call answered here and still connecting too: Telecom still says
         * RINGING), CHOOSE_SIM is WAITING_FOR_ACCOUNT, DIALING (CONNECTING, DIALING, PULLING) is OUTGOING, an
         * active, held or ended call INCALL.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#getPotentialStateFromCallList
         * not ported: boundAndWaitingForOutgoingCall (the app places its calls through Telecom, no bind waits for one)
         */
        internal fun getPotentialStateFromCallList(callList: CallsState): InCallState {
            var newState = InCallState.NO_CALLS

            val calls = callList.calls
            if (calls.any { it.phase == CallPhase.RINGING || (it.phase == CallPhase.DIALING && it.connecting) }) {
                newState = InCallState.INCOMING
            } else if (calls.any { it.phase == CallPhase.CHOOSE_SIM }) {
                newState = InCallState.WAITING_FOR_ACCOUNT
            } else if (calls.any { it.phase == CallPhase.DIALING }) {
                newState = InCallState.OUTGOING
            } else if (calls.any {
                    it.phase == CallPhase.ACTIVE || it.phase == CallPhase.HOLDING || it.phase == CallPhase.ENDED
                }
            ) {
                newState = InCallState.INCALL
            }

            return newState
        }

        /**
         * onStateChange's off hook test: an outgoing call, or a live call in the INCALL state. CallList#hasLiveCall's
         * first call is ringing, connecting, dialing or active, never held or ended: in INCALL, an active call.
         */
        internal fun isOffhook(callList: CallsState): Boolean {
            val newState = getPotentialStateFromCallList(callList)
            val hasOngoingCall = InCallState.INCALL == newState && callList.calls.any { it.phase == CallPhase.ACTIVE }
            return InCallState.PENDING_OUTGOING == newState ||
                InCallState.OUTGOING == newState ||
                hasOngoingCall
        }
    }
}

/**
 * The state updateProximitySensorMode decides on, as a value: whether the screen comes back on at once, and
 * whether the proximity wake lock is held.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ProximitySensor.java#updateProximitySensorMode
 */
data class ProximityMode(
    val audioRoute: Int,
    val isAttemptingVideoCall: Boolean,
    val isVideoCall: Boolean,
    val isRttCall: Boolean,
    val orientation: Int,
    val uiShowing: Boolean,
    val dialpadVisible: Boolean,
    val isPhoneOffhook: Boolean
) {
    fun screenOnImmediately(): Boolean {
        var screenOnImmediately =
            (CallAudioState.ROUTE_WIRED_HEADSET == audioRoute ||
                CallAudioState.ROUTE_SPEAKER == audioRoute ||
                CallAudioState.ROUTE_BLUETOOTH == audioRoute ||
                isAttemptingVideoCall ||
                isVideoCall ||
                isRttCall)

        // We do not keep the screen off when the user is outside in-call screen and we are
        // horizontal, but we do not force it on when we become horizontal until the
        // proximity sensor goes negative.
        val horizontal = (orientation == AccelerometerListener.ORIENTATION_HORIZONTAL)
        screenOnImmediately = screenOnImmediately or (!uiShowing && horizontal)

        // We do not keep the screen off when dialpad is visible, we are horizontal, and
        // the in-call screen is being shown.
        // At that moment we're pretty sure users want to use it, instead of letting the
        // proximity sensor turn off the screen by their hands.
        screenOnImmediately = screenOnImmediately or (dialpadVisible && horizontal)
        return screenOnImmediately
    }

    fun turnsOnProximitySensor(): Boolean = isPhoneOffhook && !screenOnImmediately()
}
