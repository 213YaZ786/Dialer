/*
 * Copyright (C) 2015 The Android Open Source Project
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
import android.content.SharedPreferences
import android.provider.Settings
import com.yaz.dialer.BuildConfig
import java.util.concurrent.TimeUnit

/**
 * Utility to help with tasks related to emergency calls: LineageOS Dialer's EmergencyCallUtil (Apache-2.0). Screening
 * stops blocking for two days after an emergency call, so the emergency service can call back.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/EmergencyCallUtil.java
 * The model's StorageComponent.unencryptedSharedPrefs is the device-protected file ScreeningPrefs keeps its switches
 * in: Screening runs before the first unlock too.
 */
object EmergencyCallUtil {

    // Pref key for storing the time of end of the last emergency call in milliseconds after epoch.
    private const val LAST_EMERGENCY_CALL_MS_PREF_KEY = "last_emergency_call_ms"

    // Pref key for storing whether a notification has been dispatched to notify the user that call
    // blocking has been disabled because of a recent emergency call.
    internal const val NOTIFIED_CALL_BLOCKING_DISABLED_BY_EMERGENCY_CALL_PREF_KEY =
        "notified_call_blocking_disabled_by_emergency_call"

    // Disable incoming call blocking if there was a call within the past 2 days.
    internal val RECENT_EMERGENCY_CALL_THRESHOLD_MS = TimeUnit.DAYS.toMillis(2)

    /**
     * Used for testing to specify the custom threshold value, in milliseconds for whether an
     * emergency call is "recent". The default value will be used if this custom threshold is less
     * than zero. For example, to set this threshold to 60 seconds:
     *
     * adb shell settings put system dialer_emergency_call_threshold_ms 60000
     */
    private const val RECENT_EMERGENCY_CALL_THRESHOLD_SETTINGS_KEY = "dialer_emergency_call_threshold_ms"

    // The model's System.currentTimeMillis, held here so a test can move the clock.
    internal var currentTimeMillis: () -> Long = { System.currentTimeMillis() }

    private fun unencryptedSharedPrefs(context: Context): SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences(ScreeningPrefs.FILE, Context.MODE_PRIVATE)

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/EmergencyCallUtil.java#getLastEmergencyCallTimeMillis
    fun getLastEmergencyCallTimeMillis(context: Context): Long {
        return unencryptedSharedPrefs(context)
            .getLong(LAST_EMERGENCY_CALL_MS_PREF_KEY, 0)
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/EmergencyCallUtil.java#hasRecentEmergencyCall
    fun hasRecentEmergencyCall(context: Context?): Boolean {
        if (context == null) {
            return false
        }

        val lastEmergencyCallTime = runCatching { getLastEmergencyCallTimeMillis(context) }.getOrDefault(0L)
        if (lastEmergencyCallTime == 0L) {
            return false
        }

        return (currentTimeMillis() - lastEmergencyCallTime) < getRecentEmergencyCallThresholdMs(context)
    }

    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/EmergencyCallUtil.java#recordLastEmergencyCallTime
    fun recordLastEmergencyCallTime(context: Context?) {
        if (context == null) {
            return
        }

        runCatching {
            unencryptedSharedPrefs(context)
                .edit()
                .putLong(LAST_EMERGENCY_CALL_MS_PREF_KEY, currentTimeMillis())
                .putBoolean(NOTIFIED_CALL_BLOCKING_DISABLED_BY_EMERGENCY_CALL_PREF_KEY, false)
                .apply()
        }
    }

    // The model's LogUtil.isVerboseEnabled is a debug build here; Android may refuse the read, then the default.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/EmergencyCallUtil.java#getRecentEmergencyCallThresholdMs
    private fun getRecentEmergencyCallThresholdMs(context: Context): Long {
        return if (BuildConfig.DEBUG) {
            val thresholdMs = runCatching {
                Settings.System.getLong(context.contentResolver, RECENT_EMERGENCY_CALL_THRESHOLD_SETTINGS_KEY, 0)
            }.getOrDefault(0L)
            if (thresholdMs > 0) thresholdMs else RECENT_EMERGENCY_CALL_THRESHOLD_MS
        } else {
            RECENT_EMERGENCY_CALL_THRESHOLD_MS
        }
    }
}
