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
 * limitations under the License.
 */

package com.yaz.dialer.core.call

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Provides operations for managing call-related notifications. This is used to forward intent that's requiring to
 * unlock screen and it will never be visible to user. It handles the following actions: sending an SMS from a missed
 * call. An activity, not a receiver: Android 12 and later refuse an activity started from a notification's receiver
 * or service (a trampoline), and an activity PendingIntent asks the user to unlock first.
 * LineageOS Dialer's CallLogNotificationsActivity, ported as it is; its AppCompatActivity is Android's Activity (no
 * AppCompat in the app), its translucent theme Android's.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsActivity.java#onCreate
 */
class CallLogNotificationsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = intent

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            finish()
            return
        }

        val action = intent.action
        when (action) {
            ACTION_SEND_SMS_FROM_MISSED_CALL_NOTIFICATION ->
                MissedCallNotifier.getInstance(applicationContext)
                    .sendSmsFromMissedCall(this, intent.getStringExtra(EXTRA_MISSED_CALL_NUMBER), intent.data)
            else -> Log.d("CallLogNotifications", "could not handle the intent")
        }
        finish()
    }

    companion object {
        const val ACTION_SEND_SMS_FROM_MISSED_CALL_NOTIFICATION = "com.yaz.dialer.calllog.SEND_SMS_FROM_MISSED_CALL_NOTIFICATION"

        /**
         * Extra to be included with [ACTION_SEND_SMS_FROM_MISSED_CALL_NOTIFICATION] to identify the number to text back.
         *
         * It must be a [String].
         */
        const val EXTRA_MISSED_CALL_NUMBER = "MISSED_CALL_NUMBER"
    }
}
