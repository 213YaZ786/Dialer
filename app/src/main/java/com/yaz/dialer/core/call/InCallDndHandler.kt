/*
 * Copyright (C) 2018-2023 The LineageOS Project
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

import android.app.NotificationManager
import android.content.Context
import android.telecom.Call
import com.yaz.dialer.data.settings.SettingsStore

/**
 * Do Not Disturb while a call goes on: the user's filter saved when the calls start, Android's interruption filter
 * set while a call is connecting or connected, the saved one given back after, only with the notification policy
 * access Android grants. LineageOS InCallUI's InCallDndHandler, ported as it is, told each change of the calls
 * (CallStore's listeners, InCallPresenter's).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallDndHandler.java#InCallDndHandler
 * Its preference KEY_ENABLE_DND ("incall_enable_dnd", off by default) is the app's Settings.enableDndInCall, read as
 * the model's prefs.getBoolean(KEY_ENABLE_DND, false). DialerCall is Telecom's Call, getState its details'.
 * not ported: the Log.d and Log.e lines (the app logs nothing of a call)
 */
class InCallDndHandler(context: Context, private val prefs: SettingsStore) : InCallStateListener {

    private var activeCall: Call? = null
    private val notificationManager: NotificationManager = context.getSystemService(NotificationManager::class.java)

    // Save the user's Do Not Disturb mode so that it can be restored when the call ends
    private val userSelectedDndMode: Int = notificationManager.currentInterruptionFilter

    override fun onStateChange(callList: CallStore) {
        val activeCall = callList.getActiveCall()

        if (activeCall != null && this.activeCall == null) {
            handleDndState(activeCall)
            this.activeCall = activeCall
        } else if (activeCall == null && this.activeCall != null) {
            handleDndState(this.activeCall!!)
            this.activeCall = null
        }
    }

    private fun handleDndState(call: Call) {
        if (!prefs.current.enableDndInCall) {
            return
        }
        if (isConnectingOrConnected(call)) {
            setDoNotDisturbMode(NotificationManager.INTERRUPTION_FILTER_NONE)
        } else {
            setDoNotDisturbMode(userSelectedDndMode)
        }
    }

    private fun setDoNotDisturbMode(newMode: Int) {
        if (notificationManager.isNotificationPolicyAccessGranted) {
            notificationManager.setInterruptionFilter(newMode)
        }
    }

    /**
     * DialerCallState#isConnectingOrConnected of the call's state, in Telecom's states as DialerCall#translateState
     * maps them: NEW and CONNECTING are its CONNECTING, RINGING its INCOMING and CALL_WAITING, PULLING_CALL its
     * PULLING, HOLDING its ONHOLD; a call inside a conference is DialerCall#getState's CONFERENCED.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/state/DialerCallState.java#isConnectingOrConnected
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#getState
     * not ported: REDIALING (DialerCall's own state, no Telecom state is it)
     */
    private fun isConnectingOrConnected(call: Call): Boolean {
        if (call.parent != null) {
            return true
        }
        return when (call.details.state) {
            Call.STATE_ACTIVE,
            Call.STATE_RINGING,
            Call.STATE_NEW,
            Call.STATE_CONNECTING,
            Call.STATE_DIALING,
            Call.STATE_PULLING_CALL,
            Call.STATE_HOLDING -> true
            else -> false
        }
    }
}
