/*
 * Copyright (C) 2016 The Android Open Source Project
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
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.hardware.display.DisplayManager.DisplayListener
import android.os.PowerManager
import android.util.ArraySet
import android.view.Display

/**
 * This class prevents users from accidentally answering calls by keeping the screen off until the
 * proximity sensor is unblocked. If the screen is already on or if this is a call waiting call then
 * nothing is done.
 *
 * LineageOS InCallUI's AnswerProximitySensor (Apache-2.0). Its DialerCall is the ringing call's id in CallStore: the
 * call screen hands it each new state (onDialerCallUpdate), and a call gone from the state is its disconnect.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/AnswerProximitySensor.java#AnswerProximitySensor
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/AnswerProximitySensor.java#shouldUse
 * not ported: onDialerCallChildNumberChange (DialerCallListener's empty method: no listener interface here)
 * not ported: onDialerCallLastForwardedNumberChange (DialerCallListener's empty method)
 * not ported: onDialerCallUpgradeToVideo (DialerCallListener's empty method)
 * not ported: onWiFiToLteHandover (DialerCallListener's empty method)
 * not ported: onHandoverToWifiFailure (DialerCallListener's empty method)
 * not ported: onInternationalCallOnWifi (DialerCallListener's empty method)
 * not ported: onDialerCallSessionModificationStateChange (DialerCallListener's empty method)
 * not ported: LogUtil (its lines: the app logs nothing of a call), Trace (its sections)
 */
class AnswerProximitySensor(
    context: Context,
    private val callId: Int,
    pseudoScreenState: PseudoScreenState
) : AnswerProximityWakeLock.ScreenOnListener {

    private val answerProximityWakeLock: AnswerProximityWakeLock

    // call.addListener(this) / removeListener(this): the call screen hands the calls in while this is true.
    private var listening = true

    init {
        // acquiring lock
        answerProximityWakeLock = PseudoProximityWakeLock(context, pseudoScreenState)
        answerProximityWakeLock.setScreenOnListener(this)
        answerProximityWakeLock.acquire()
    }

    fun cleanup() {
        listening = false
        releaseProximityWakeLock()
    }

    private fun releaseProximityWakeLock() {
        if (answerProximityWakeLock.isHeld()) {
            // releasing lock
            answerProximityWakeLock.release()
        }
    }

    fun onDialerCallDisconnect() {
        cleanup()
    }

    /** The calls changed: the call no longer there is its disconnect, the call no longer ringing its update. */
    fun onDialerCallUpdate(callList: CallsState) {
        if (!listening) return
        val call = callList.calls.firstOrNull { it.id == callId }
        if (call == null || call.phase == CallPhase.ENDED) {
            onDialerCallDisconnect()
        } else if (call.phase != CallPhase.RINGING) {
            // no longer incoming, cleaning up
            cleanup()
        }
    }

    override fun onScreenOn() {
        cleanup()
    }

    internal val isHeld: Boolean get() = answerProximityWakeLock.isHeld()

    companion object {
        /**
         * not ported: config_answer_proximity_sensor_enabled (LineageOS's overlay, true in lineage_config.xml)
         */
        fun shouldUse(context: Context, call: CallInfo): Boolean {
            // Don't use the AnswerProximitySensor for call waiting and other states. Those states are
            // handled by the general ProximitySensor code.
            if (call.phase != CallPhase.RINGING) {
                // call state is not incoming
                return false
            }

            if (!context.getSystemService(PowerManager::class.java)
                    .isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)
            ) {
                // wake lock level not supported
                return false
            }

            if (isDefaultDisplayOn(context)) {
                // display is already on
                return false
            }

            return true
        }

        private fun isDefaultDisplayOn(context: Context): Boolean {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            return display?.state == Display.STATE_ON
        }
    }
}

/**
 * Interface to wrap around the [android.os.PowerManager.WakeLock] for custom implementations.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/AnswerProximityWakeLock.java#AnswerProximityWakeLock
 */
interface AnswerProximityWakeLock {

    /** Called when the wake lock turned the screen back on. */
    fun interface ScreenOnListener {
        fun onScreenOn()
    }

    fun acquire()

    fun release()

    fun isHeld(): Boolean

    fun setScreenOnListener(listener: ScreenOnListener?)
}

/**
 * Stores a fake screen on/off state for the call screen (InCallActivity in the model). If the call screen sees the
 * state is off, it draws a black view over the activity pretending the screen is off.
 *
 * If the screen is already touched when the screen is turned on, the OS behavior is sending a
 * new DOWN event once the point started moving and then behave as a normal gesture. To prevent
 * accidental answer/rejects, touches that started when the screen is off should be ignored.
 *
 * a bug on certain devices with N-DR1, if the screen is already touched when the screen is
 * turned on, a "DOWN MOVE UP" will be sent for each movement before the touch is actually released.
 * These events is hard to discern from other normal events, and keeping the screen on reduces its'
 * probability.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/PseudoScreenState.java#PseudoScreenState
 */
class PseudoScreenState {

    /** Notifies when the on state has changed. */
    fun interface StateChangedListener {
        fun onPseudoScreenStateChanged(isOn: Boolean)
    }

    private val listeners: MutableSet<StateChangedListener> = ArraySet()

    private var on = true

    fun isOn(): Boolean = on

    fun setOn(value: Boolean) {
        if (on != value) {
            on = value
            for (listener in listeners) {
                listener.onPseudoScreenStateChanged(on)
            }
        }
    }

    fun addListener(listener: StateChangedListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: StateChangedListener) {
        listeners.remove(listener)
    }
}

/**
 * A fake PROXIMITY_SCREEN_OFF_WAKE_LOCK implemented by the app. It will use [PseudoScreenState] to fake a black
 * screen when the proximity sensor is near.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/PseudoProximityWakeLock.java#PseudoProximityWakeLock
 * not ported: LogUtil (its line: the app logs nothing of a call)
 */
class PseudoProximityWakeLock(
    private val context: Context,
    private val pseudoScreenState: PseudoScreenState
) : AnswerProximityWakeLock, SensorEventListener {

    private val proximitySensor: Sensor?

    private var listener: AnswerProximityWakeLock.ScreenOnListener? = null
    private var isHeld = false

    init {
        pseudoScreenState.setOn(true)
        proximitySensor = context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_PROXIMITY)
    }

    override fun acquire() {
        isHeld = true
        context.getSystemService(SensorManager::class.java)
            .registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    override fun release() {
        isHeld = false
        context.getSystemService(SensorManager::class.java).unregisterListener(this)
        pseudoScreenState.setOn(true)
    }

    override fun isHeld(): Boolean = isHeld

    override fun setScreenOnListener(listener: AnswerProximityWakeLock.ScreenOnListener?) {
        this.listener = listener
    }

    override fun onSensorChanged(sensorEvent: SensorEvent) {
        val near = sensorEvent.values[0] < sensorEvent.sensor.maximumRange
        pseudoScreenState.setOn(!near)
        if (!near && listener != null) {
            listener?.onScreenOn()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, i: Int) {}
}

/**
 * The normal PROXIMITY_SCREEN_OFF_WAKE_LOCK provided by the OS. The model's AnswerProximitySensor builds the
 * PseudoProximityWakeLock alone (lineage-23.0's constructor); this one stays beside it as the model keeps it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/SystemProximityWakeLock.java#SystemProximityWakeLock
 * not ported: LogUtil (its line: the app logs nothing of a call)
 */
class SystemProximityWakeLock(private val context: Context) : AnswerProximityWakeLock, DisplayListener {

    private val wakeLock: PowerManager.WakeLock =
        context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, TAG)

    private var listener: AnswerProximityWakeLock.ScreenOnListener? = null

    // The display listener stays registered after the wake lock's timeout (RING_MS) lets it go: the lock counts as held
    // until release() has unregistered it, so AnswerProximitySensor's cleanup still reaches release().
    private var displayListenerRegistered = false

    override fun acquire() {
        // A ringing call's bound, far beyond Telecom's ring timeout.
        wakeLock.acquire(RING_MS)
        context.getSystemService(DisplayManager::class.java).registerDisplayListener(this, null)
        displayListenerRegistered = true
    }

    override fun release() {
        if (wakeLock.isHeld) {
            wakeLock.release()
        }
        context.getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
        displayListenerRegistered = false
    }

    override fun isHeld(): Boolean = wakeLock.isHeld || displayListenerRegistered

    override fun setScreenOnListener(listener: AnswerProximityWakeLock.ScreenOnListener?) {
        this.listener = listener
    }

    override fun onDisplayAdded(displayId: Int) {}

    override fun onDisplayRemoved(displayId: Int) {}

    override fun onDisplayChanged(displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) {
            if (isDefaultDisplayOn(context)) {
                // display turned on
                listener?.onScreenOn()
            }
        }
    }

    private companion object {
        private const val TAG = "dialer:SystemProximity"
        private const val RING_MS = 5 * 60 * 1000L

        private fun isDefaultDisplayOn(context: Context): Boolean {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            return display != null && display.state != Display.STATE_OFF
        }
    }
}
