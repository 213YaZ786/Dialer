/*
 * Copyright 2014, The Android Open Source Project
 * Copyright (C) 2017-2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.yaz.dialer.core.helplines

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog.Calls
import android.telecom.PhoneAccountHandle
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.WorkerThread
import com.yaz.dialer.data.calllog.TelecomUtil

/**
 * The call log without the helplines' calls. LineageOS's Telecom never writes them (CallLogManager#okayToLogCall,
 * "Don't log sensitive numbers"); Android's own Telecom does, so the dialer, owner of the log (WRITE_CALL_LOG), takes
 * them out again: each row tested as okayToLogCall tests a call. Reads the SIMs: called off the main thread only.
 * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallLogManager.java#okayToLogCall
 */
class SensitiveCallLog(context: Context) {

    private val mContext: Context = context.applicationContext
    private val mSensitivePhoneNumbers: SensitivePhoneNumbers = SensitivePhoneNumbers.getInstance(mContext)

    // One answer per number and account within a pass over the log: isSensitiveNumber asks the SIMs each time.
    private val okayToLog = HashMap<Pair<String, PhoneAccountHandle?>, Boolean>()

    /**
     * CallLogManager#okayToLogCall, its sensitive number test: the call's subscription read from its account
     * (mPhoneAccountRegistrar.getSubscriptionIdForPhoneAccount, here TelephonyManager#getSubscriptionId of the handle;
     * INVALID_SUBSCRIPTION_ID without one, as CallerInfoUtils passes it), then the number tested against the helplines of
     * every SIM's network.
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallLogManager.java#okayToLogCall
     * not ported: isEmergency (Android's Telecom applies it before it writes the row)
     * not ported: isUnloggableNumber (Android's Telecom applies it before it writes the row)
     */
    @WorkerThread
    fun okayToLogCall(accountHandle: PhoneAccountHandle?, number: String?): Boolean {
        if (number.isNullOrEmpty()) {
            return true
        }
        return okayToLog.getOrPut(number to accountHandle) {
            val subId = accountHandle?.let {
                runCatching {
                    try {
                        mContext.getSystemService(TelephonyManager::class.java)?.getSubscriptionId(it)
                    } catch (e: SecurityException) {
                        null
                    }
                }.getOrNull()
            } ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID

            // Don't log sensitive numbers. A telephony service that fails reads as not sensitive, as Telecom's own
            // getSystemService returning null does.
            val isSensitiveNumber = runCatching { mSensitivePhoneNumbers.isSensitiveNumber(mContext, number, subId) }.getOrDefault(false)

            !isSensitiveNumber
        }
    }

    companion object {
        /**
         * Takes the helplines' rows out of the log (SensitiveCallsQuery, then DeleteSensitiveCallsWorker) and returns
         * their ids, so a reader leaves them out even when the delete is refused. Off the main thread.
         */
        @JvmStatic
        @WorkerThread
        fun deleteSensitiveCalls(context: Context): Set<Long> {
            val appContext = context.applicationContext
            val sensitiveIds = SensitiveCallsQuery(appContext, appContext.contentResolver).query()
            if (sensitiveIds.isNotEmpty()) {
                DeleteSensitiveCallsWorker(appContext).doInBackground(sensitiveIds)
            }
            return sensitiveIds
        }
    }
}

/**
 * The log's rows that okayToLogCall refuses, read as CallLogNotificationsQueryHelper's DefaultNewCallsQuery reads the new
 * calls: READ_CALL_LOG checked first, a projection of the columns needed (here _ID, the number and its account only),
 * the provider's RuntimeException caught. Every row of the log is tested: no NEW, TYPE or IS_READ selection.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsQueryHelper.java#DefaultNewCallsQuery
 * not ported: queryUnreadVoicemail (no voicemail is looked up here)
 * not ported: createNewCallsFromCursor (only the row's _ID is kept)
 */
private class SensitiveCallsQuery(private val context: Context, private val contentResolver: ContentResolver) {

    @WorkerThread
    fun query(): Set<Long> {
        if (context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "no READ_CALL_LOG permission, returning nothing for calls lookup.")
            return emptySet()
        }
        val sensitiveCallLog = SensitiveCallLog(context)
        return try {
            contentResolver.query(Calls.CONTENT_URI, PROJECTION, null, null, null)?.use { cursor ->
                val sensitiveIds = HashSet<Long>()
                while (cursor.moveToNext()) {
                    val accountHandle = TelecomUtil.composePhoneAccountHandle(
                        cursor.getString(PHONE_ACCOUNT_COMPONENT_NAME_COLUMN_INDEX),
                        cursor.getString(PHONE_ACCOUNT_ID_COLUMN_INDEX)
                    )
                    if (!sensitiveCallLog.okayToLogCall(accountHandle, cursor.getString(NUMBER_COLUMN_INDEX))) {
                        sensitiveIds += cursor.getLong(ID_COLUMN_INDEX)
                    }
                }
                sensitiveIds
            }.orEmpty()
        } catch (e: RuntimeException) {
            Log.w(TAG, "exception when querying the call log for sensitive calls")
            emptySet()
        }
    }

    companion object {
        private const val TAG = "SensitiveCallsQuery"

        private val PROJECTION = arrayOf(
            Calls._ID,
            Calls.NUMBER,
            Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            Calls.PHONE_ACCOUNT_ID
        )

        private const val ID_COLUMN_INDEX = 0
        private const val NUMBER_COLUMN_INDEX = 1
        private const val PHONE_ACCOUNT_COMPONENT_NAME_COLUMN_INDEX = 2
        private const val PHONE_ACCOUNT_ID_COLUMN_INDEX = 3
    }
}

/**
 * Deletes the given rows of the log (the provider tells whoever follows it), as ClearCallLogDialog's ClearCallLogWorker deletes
 * every row: here only the rows by their _ID, by chunks, WRITE_CALL_LOG checked and a SecurityException swallowed.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/ClearCallLogDialog.java#ClearCallLogWorker
 * not ported: getCachedNumberLookupService (no outside lookup service's cache here)
 * not ported: clearAllCacheEntries (no outside lookup service's cache here)
 */
private class DeleteSensitiveCallsWorker(private val appContext: Context) {

    @WorkerThread
    fun doInBackground(ids: Collection<Long>) {
        if (appContext.checkSelfPermission(Manifest.permission.WRITE_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            ids.chunked(200).forEach { chunk ->
                appContext.contentResolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${chunk.joinToString(",")})", null)
            }
            // No notifyChange here: the call log's provider notifies its observers itself when a delete removed rows.
        } catch (e: SecurityException) {
            Log.w("DeleteSensitiveCalls", "call log not writable")
        }
    }
}
