/*
 * Copyright (C) 2017 The Android Open Source Project
 * Copyright (C) 2020-2023 The LineageOS Project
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
import android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID
import android.telephony.TelephonyManager
import com.yaz.dialer.core.helplines.SensitivePhoneNumbers

/**
 * Helper class to handle all post call actions: LineageOS Dialer's PostCall (Apache-2.0). After a short outgoing call
 * the user hung up, the main screen offers "Say why you called" with "Send message" for 8 seconds, once.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java
 * The model's keys are kept in memory only, never in SharedPreferences: the number of a call is not written to
 * storage, and the model's 30-second window leaves nothing worth keeping past the process.
 * not ported: closePrompt (no caller in the model; the pane is DialerApp's state)
 * not ported: promptUserToViewSentMessage (Dialer sends nothing itself: the SMS app writes, one job each)
 * not ported: onMessageSent (only PostCallActivity's sending calls it)
 * not ported: shouldPromptUserToViewSentMessage (no message is ever sent from Dialer)
 * not ported: onDismissed (the callback of the sent message's Snackbar)
 * not ported: isEnabled (always true in the model)
 * not ported: PostCallActivity (its canned messages: the SMS app's composer takes the number)
 */
object PostCall {

    private const val KEY_POST_CALL_CALL_DISCONNECT_TIME = "post_call_call_disconnect_time"
    private const val KEY_POST_CALL_CALL_CONNECT_TIME = "post_call_call_connect_time"
    private const val KEY_POST_CALL_CALL_NUMBER = "post_call_call_number"
    private const val KEY_POST_CALL_DISCONNECT_PRESSED = "post_call_disconnect_pressed"

    // StorageComponent's unencryptedSharedPrefs, held in memory.
    private val unencryptedSharedPrefs = HashMap<String, Any>()

    /** The time of day, System.currentTimeMillis as the model reads it; a test sets its own. */
    internal var clock: () -> Long = System::currentTimeMillis

    /**
     * The number to offer a message to, or null: the model's promptUserForMessageIfNecessary, its Snackbar drawn by
     * DialerApp's pane when a number comes back.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#promptUserForMessageIfNecessary
     */
    @Synchronized
    fun promptUserForMessageIfNecessary(context: Context): String? {
        if (shouldPromptUserToSendMessage(context)) {
            return promptUserToSendMessage()
        } else {
            clear()
        }
        return null
    }

    /**
     * The model's promptUserToSendMessage, its storage part: the number handed to the pane, and the disconnect time
     * removed so the prompt shows once. Its Snackbar is DialerApp's promptUserToSendMessage.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#promptUserToSendMessage
     */
    private fun promptUserToSendMessage(): String {
        val number = checkNotNull(getPhoneNumber())
        unencryptedSharedPrefs.remove(KEY_POST_CALL_CALL_DISCONNECT_TIME)
        return number
    }

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#onDisconnectPressed
     */
    @Synchronized
    fun onDisconnectPressed() {
        unencryptedSharedPrefs[KEY_POST_CALL_DISCONNECT_PRESSED] = true
    }

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#onCallDisconnected
     */
    @Synchronized
    fun onCallDisconnected(number: String?, callConnectedMillis: Long) {
        unencryptedSharedPrefs[KEY_POST_CALL_CALL_CONNECT_TIME] = callConnectedMillis
        unencryptedSharedPrefs[KEY_POST_CALL_CALL_DISCONNECT_TIME] = clock()
        // SharedPreferences' putString of null removes the key.
        if (number != null) {
            unencryptedSharedPrefs[KEY_POST_CALL_CALL_NUMBER] = number
        } else {
            unencryptedSharedPrefs.remove(KEY_POST_CALL_CALL_NUMBER)
        }
    }

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#clear
     */
    @Synchronized
    fun clear() {
        unencryptedSharedPrefs.remove(KEY_POST_CALL_CALL_DISCONNECT_TIME)
        unencryptedSharedPrefs.remove(KEY_POST_CALL_CALL_NUMBER)
        unencryptedSharedPrefs.remove(KEY_POST_CALL_CALL_CONNECT_TIME)
        unencryptedSharedPrefs.remove(KEY_POST_CALL_DISCONNECT_PRESSED)
    }

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#shouldPromptUserToSendMessage
     */
    @Synchronized
    internal fun shouldPromptUserToSendMessage(context: Context): Boolean {
        val disconnectTimeMillis = unencryptedSharedPrefs[KEY_POST_CALL_CALL_DISCONNECT_TIME] as? Long ?: -1
        val connectTimeMillis = unencryptedSharedPrefs[KEY_POST_CALL_CALL_CONNECT_TIME] as? Long ?: -1

        val timeSinceDisconnect = clock() - disconnectTimeMillis
        val callDurationMillis = disconnectTimeMillis - connectTimeMillis

        val callDisconnectedByUser = unencryptedSharedPrefs[KEY_POST_CALL_DISCONNECT_PRESSED] as? Boolean ?: false
        val number = unencryptedSharedPrefs[KEY_POST_CALL_CALL_NUMBER] as? String

        // As CallStore asks it: a telephony service that fails reads as not sensitive.
        val isSensitiveNumber = number != null && runCatching {
            SensitivePhoneNumbers.getInstance(context).isSensitiveNumber(context, number, INVALID_SUBSCRIPTION_ID)
        }.getOrDefault(false)

        return disconnectTimeMillis != -1L &&
            connectTimeMillis != -1L &&
            isSimReady(context) &&
            30_000 > timeSinceDisconnect &&
            (connectTimeMillis == 0L || 35_000 > callDurationMillis) &&
            getPhoneNumber() != null &&
            callDisconnectedByUser &&
            !isSensitiveNumber
    }

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#getPhoneNumber
     */
    private fun getPhoneNumber(): String? = unencryptedSharedPrefs[KEY_POST_CALL_CALL_NUMBER] as? String

    /**
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#isSimReady
     */
    private fun isSimReady(context: Context): Boolean =
        context.getSystemService(TelephonyManager::class.java)?.simState == TelephonyManager.SIM_STATE_READY
}
