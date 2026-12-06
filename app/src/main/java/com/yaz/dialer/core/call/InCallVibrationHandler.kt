/*
 * Copyright (C) 2014 The CyanogenMod Project
 * Copyright (C) 2023-2024 The LineageOS Project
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
 * limitations under the License.
 */

package com.yaz.dialer.core.call

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.telecom.Call
import android.telecom.DisconnectCause
import com.yaz.dialer.data.settings.SettingsStore

/**
 * The vibrations of a call: the call going out answered, the 45 second mark of every minute of a call going out, a
 * second call waiting, the other side hanging up. LineageOS InCallUI's InCallVibrationHandler, ported as it is: a
 * Handler on the main looper told each change of the calls (CallStore's listeners, InCallPresenter's), its timings,
 * patterns and conditions the model's.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallVibrationHandler.java#InCallVibrationHandler
 * Its preferences are the app's SettingsStore, read as the model's prefs.getBoolean(key, false): KEY_VIBRATE_OUTGOING
 * ("incall_vibrate_outgoing") is Settings.vibrateOnAnswer, the switch Dialer already had, its stored value kept;
 * KEY_VIBRATE_CALL_WAITING vibrateCallWaiting, KEY_VIBRATE_45SECS vibrate45Secs, KEY_VIBRATE_HANGUP vibrateHangup.
 * DialerCall is Telecom's Call: isOutgoing its DIRECTION_OUTGOING, getConnectTimeMillis, getDisconnectCause and
 * getState its details'.
 * not ported: the Log.d lines (the app logs nothing of a call)
 */
class InCallVibrationHandler(context: Context, private val prefs: SettingsStore) :
    Handler(Looper.getMainLooper()), InCallStateListener {

    private val vibrator: Vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private var activeCall: Call? = null

    override fun handleMessage(msg: Message) {
        when (msg.what) {
            MSG_VIBRATE_45_SEC -> {
                vibrate(70, 0, 0)
                sendEmptyMessageDelayed(MSG_VIBRATE_45_SEC, 60000)
            }
        }
    }

    override fun onStateChange(callList: CallStore) {
        val activeCall = callList.getActiveCall()

        if (activeCall != null && this.activeCall == null) {
            if (isOutgoing(activeCall)) {
                handleOutgoingCallVibration(activeCall)
            }
            this.activeCall = activeCall
        } else if (activeCall != null && callList.getIncomingCall() != null &&
            callList.getIncomingCall() != activeCall
        ) {
            handleCallWaitingVibration(activeCall)
        } else if (activeCall == null && this.activeCall != null) {
            handleCallEnd(this.activeCall!!)
            this.activeCall = null
        }
    }

    // DialerCall#isOutgoing: the call this phone placed.
    private fun isOutgoing(call: Call): Boolean = call.details.callDirection == Call.Details.DIRECTION_OUTGOING

    private fun handleOutgoingCallVibration(call: Call) {
        val durationMillis = System.currentTimeMillis() - call.details.connectTimeMillis

        if (prefs.current.vibrateOnAnswer && durationMillis < 200) {
            vibrate(100, 200, 0)
        }
        if (prefs.current.vibrate45Secs) {
            start45SecondVibration(durationMillis)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun handleCallWaitingVibration(call: Call) {
        if (prefs.current.vibrateCallWaiting) {
            vibrate(200, 300, 500)
        }
    }

    private fun handleCallEnd(call: Call) {
        val durationMillis = System.currentTimeMillis() - call.details.connectTimeMillis
        val cause: DisconnectCause? = call.details.disconnectCause
        val localDisconnect =
            // Disconnection not yet processed
            call.details.state == Call.STATE_DISCONNECTING ||
                // Disconnection already processed
                (cause != null && cause.code == DisconnectCause.LOCAL)

        if (prefs.current.vibrateHangup && !localDisconnect && durationMillis > 500) {
            vibrate(50, 100, 50)
        }
        // Stop 45-second vibration
        removeMessages(MSG_VIBRATE_45_SEC)
    }

    private fun start45SecondVibration(callDurationMillis: Long) {
        val callDurationMillis = callDurationMillis % 60000
        removeMessages(MSG_VIBRATE_45_SEC)

        val timer: Long = if (callDurationMillis > 45000) {
            // Schedule the alarm at the next minute + 45 secs
            45000 + 60000 - callDurationMillis
        } else {
            // Schedule the alarm at the first 45 second mark
            45000 - callDurationMillis
        }
        sendEmptyMessageDelayed(MSG_VIBRATE_45_SEC, timer)
    }

    // The attributes as the model's createForUsage(USAGE_COMMUNICATION_REQUEST); Vibrator#vibrate takes them from
    // Android 13, the app's minimum (12) vibrates with the effect alone.
    private fun vibrate(v1: Int, p1: Int, v2: Int) {
        val pattern = longArrayOf(0, v1.toLong(), p1.toLong(), v2.toLong())
        val effect = VibrationEffect.createWaveform(pattern, -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)
            vibrator.vibrate(effect, attributes)
        } else {
            vibrator.vibrate(effect)
        }
    }

    private companion object {
        const val MSG_VIBRATE_45_SEC = 1
    }
}
