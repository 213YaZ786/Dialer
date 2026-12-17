/*
 * Copyright (C) 2011 The Android Open Source Project
 * Copyright (C) 2013 Android Open Kang Project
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
 * limitations under the License.
 *
 * Ported from LineageOS's Dialer:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#fetchCalls
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#processData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#mergeItemsByNumber
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQuery.java#CallStatsQuery
 */
package com.yaz.dialer.core.callstats

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.provider.CallLog.Calls
import android.telecom.PhoneAccountHandle
import android.telephony.PhoneNumberUtils
import android.util.Log
import androidx.annotation.WorkerThread
import com.yaz.dialer.core.helplines.SensitiveCallLog
import com.yaz.dialer.data.calllog.TelecomUtil

/**
 * The columns the statistics read, in the model's order, and their indexes.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQuery.java#CallStatsQuery
 */
object CallStatsQuery {
    @JvmField
    val _PROJECTION = arrayOf(
        Calls._ID, // 0
        Calls.NUMBER, // 1
        Calls.DATE, // 2
        Calls.DURATION, // 3
        Calls.TYPE, // 4
        Calls.COUNTRY_ISO, // 5
        Calls.GEOCODED_LOCATION, // 6
        Calls.CACHED_NAME, // 7
        Calls.CACHED_NUMBER_TYPE, // 8
        Calls.CACHED_NUMBER_LABEL, // 9
        Calls.CACHED_LOOKUP_URI, // 10
        Calls.CACHED_MATCHED_NUMBER, // 11
        Calls.CACHED_NORMALIZED_NUMBER, // 12
        Calls.CACHED_PHOTO_ID, // 13
        Calls.CACHED_FORMATTED_NUMBER, // 14
        Calls.NUMBER_PRESENTATION, // 15
        Calls.PHONE_ACCOUNT_COMPONENT_NAME, // 16
        Calls.PHONE_ACCOUNT_ID, // 17
        Calls.POST_DIAL_DIGITS // 18
    )

    const val ID = 0
    const val NUMBER = 1
    const val DATE = 2
    const val DURATION = 3
    const val CALL_TYPE = 4
    const val COUNTRY_ISO = 5
    const val GEOCODED_LOCATION = 6
    const val CACHED_NAME = 7
    const val CACHED_NUMBER_TYPE = 8
    const val CACHED_NUMBER_LABEL = 9
    const val CACHED_LOOKUP_URI = 10
    const val CACHED_MATCHED_NUMBER = 11
    const val CACHED_NORMALIZED_NUMBER = 12
    const val CACHED_PHOTO_ID = 13
    const val CACHED_FORMATTED_NUMBER = 14
    const val NUMBER_PRESENTATION = 15
    const val ACCOUNT_COMPONENT_NAME = 16
    const val ACCOUNT_ID = 17
    const val POST_DIAL_DIGITS = 18
}

/**
 * What the call log cached of a number's contact, the fields of the model's phonenumbercache ContactInfo that
 * getContactInfoFromCallStats fills. A data class, so two equal infos are equal keys, as ContactInfo's equals.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#getContactInfoFromCallStats
 */
data class ContactInfo(
    val lookupUri: Uri? = null,
    val name: String? = null,
    val nameAlternative: String? = null,
    val type: Int = 0,
    val label: String? = null,
    val number: String? = null,
    val normalizedNumber: String? = null,
    val formattedNumber: String? = null,
    val photoId: Long = 0,
    val photoUri: Uri? = null
)

/**
 * Class to handle call-log queries, optionally with a date-range filter: CallStatsQueryHandler, its AsyncQueryHandler
 * turned into a function the screen calls on Dispatchers.IO. A helpline's rows never reach the statistics: they are
 * taken out of the log first and skipped even when the delete is refused, as CallHistory's load does
 * (SensitiveCallLog.deleteSensitiveCalls).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#fetchCalls
 * not ported: CatchingWorkerHandler (its catch of SQLiteDiskIOException, SQLiteFullException and
 * SQLiteDatabaseCorruptException is fetchCalls' below; no worker thread of its own)
 * not ported: createHandler (no AsyncQueryHandler)
 * not ported: onQueryComplete (fetchCalls returns processData's result)
 * not ported: handleMessage (the same)
 * not ported: Listener (the caller takes fetchCalls' result)
 * not ported: onCallsFetched (the same)
 */
class CallStatsQueryHandler(private val context: Context) {

    /**
     * The calls between [from] and [to] (-1 for no bound) over [account] (null for every account), grouped by number.
     * The model's query on CONTENT_URI_WITH_VOICEMAIL; refused (an app that is not the default dialer may not read
     * voicemail rows), the same query on CONTENT_URI, the URI CallHistory reads.
     */
    @WorkerThread
    fun fetchCalls(from: Long, to: Long, account: PhoneAccountHandle?): Map<ContactInfo, CallStatsDetails> {
        val selection = StringBuilder()
        val selectionArgs = ArrayList<String>()

        if (from != -1L) {
            selection.append(String.format("(%s > ?)", Calls.DATE))
            selectionArgs.add(from.toString())
        }
        if (to != -1L) {
            if (selection.isNotEmpty()) {
                selection.append(" AND ")
            }
            selection.append(String.format("(%s < ?)", Calls.DATE))
            selectionArgs.add(to.toString())
        }
        if (account != null) {
            if (selection.isNotEmpty()) {
                selection.append(" AND ")
            }
            selection.append(String.format("(%s = ?)", Calls.PHONE_ACCOUNT_ID))
            selectionArgs.add(account.id)
        }

        val sensitiveIds = SensitiveCallLog.deleteSensitiveCalls(context)
        val cursor = try {
            try {
                context.contentResolver.query(
                    Calls.CONTENT_URI_WITH_VOICEMAIL, CallStatsQuery._PROJECTION, selection.toString(),
                    selectionArgs.toTypedArray(), Calls.NUMBER + " ASC"
                )
            } catch (e: SecurityException) {
                context.contentResolver.query(
                    Calls.CONTENT_URI, CallStatsQuery._PROJECTION, selection.toString(),
                    selectionArgs.toTypedArray(), Calls.NUMBER + " ASC"
                )
            }
        } catch (e: SQLiteDiskIOException) {
            Log.w(TAG, "Exception on background worker thread")
            null
        } catch (e: SQLiteFullException) {
            Log.w(TAG, "Exception on background worker thread")
            null
        } catch (e: SQLiteDatabaseCorruptException) {
            Log.w(TAG, "Exception on background worker thread")
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "call log not readable")
            null
        } ?: return emptyMap()
        return processData(cursor, sensitiveIds)
    }

    companion object {
        private const val TAG = "CallStatsQueryHandler"

        /**
         * The rows, sorted by number, folded into one CallStatsDetails per number (a row whose number compares equal to
         * the pending one adds to it), then the numbers written differently merged (mergeItemsByNumber). Rows of
         * [skipIds] are left out. The cursor is closed.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#processData
         */
        fun processData(cursor: Cursor, skipIds: Set<Long> = emptySet()): Map<ContactInfo, CallStatsDetails> {
            val result = HashMap<ContactInfo, CallStatsDetails>()
            val infos = ArrayList<ContactInfo>()
            val calls = ArrayList<CallStatsDetails>()
            var pending: CallStatsDetails? = null

            cursor.moveToFirst()

            while (!cursor.isAfterLast) {
                if (cursor.getLong(CallStatsQuery.ID) in skipIds) {
                    cursor.moveToNext()
                    continue
                }
                val number = cursor.getString(CallStatsQuery.NUMBER)
                val duration = cursor.getLong(CallStatsQuery.DURATION)
                val callType = cursor.getInt(CallStatsQuery.CALL_TYPE)

                if (pending == null || !phoneNumbersEqual(pending.number, number)) {
                    val date = cursor.getLong(CallStatsQuery.DATE)
                    val numberPresentation = cursor.getInt(CallStatsQuery.NUMBER_PRESENTATION)
                    val countryIso = cursor.getString(CallStatsQuery.COUNTRY_ISO)
                    val geocode = cursor.getString(CallStatsQuery.GEOCODED_LOCATION)
                    val postDialDigits = cursor.getString(CallStatsQuery.POST_DIAL_DIGITS)
                    val info = getContactInfoFromCallStats(cursor)
                    val accountHandle = TelecomUtil.composePhoneAccountHandle(
                        cursor.getString(CallStatsQuery.ACCOUNT_COMPONENT_NAME),
                        cursor.getString(CallStatsQuery.ACCOUNT_ID)
                    )

                    pending = CallStatsDetails(
                        number, numberPresentation, postDialDigits,
                        accountHandle, info, countryIso, geocode, date
                    )
                    infos.add(info)
                    calls.add(pending)
                }

                pending.addTimeOrMissed(callType, duration)
                cursor.moveToNext()
            }

            cursor.close()
            mergeItemsByNumber(calls, infos)

            for (i in calls.indices) {
                result[infos[i]] = calls[i]
            }

            return result
        }

        /**
         * Two items of numbers written differently but equal (PhoneNumberUtils.compare) become one: the later one's
         * counters added to the earlier one, then reset and removed.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#mergeItemsByNumber
         */
        private fun mergeItemsByNumber(calls: MutableList<CallStatsDetails>, infos: MutableList<ContactInfo>) {
            // temporarily store items marked for removal
            val callsToRemove = ArrayList<CallStatsDetails>()
            val infosToRemove = ArrayList<ContactInfo>()

            for (i in calls.indices) {
                val outerItem = calls[i]
                // An item already merged into an earlier one stays out of the count.
                if (outerItem in callsToRemove) continue
                val currentFormattedNumber = outerItem.number

                for (j in calls.size - 1 downTo i + 1) {
                    val innerItem = calls[j]
                    if (innerItem in callsToRemove) continue
                    val innerNumber = innerItem.number

                    if (phoneNumbersEqual(currentFormattedNumber, innerNumber)) {
                        outerItem.mergeWith(innerItem)
                        //make sure we're not counting twice in case we're dealing with
                        //multiple different formats
                        innerItem.reset()
                        callsToRemove.add(innerItem)
                        infosToRemove.add(infos[j])
                    }
                }
            }

            for (call in callsToRemove) {
                val at = calls.indexOfFirst { it === call }
                calls.removeAt(at)
                infos.removeAt(at)
            }
        }

        /**
         * The contact the call log cached on the row, as the model reads it.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#getContactInfoFromCallStats
         */
        private fun getContactInfoFromCallStats(c: Cursor): ContactInfo {
            val matchedNumber = c.getString(CallStatsQuery.CACHED_MATCHED_NUMBER)
            return ContactInfo(
                lookupUri = c.getString(CallStatsQuery.CACHED_LOOKUP_URI)?.let { runCatching { Uri.parse(it) }.getOrNull() },
                name = c.getString(CallStatsQuery.CACHED_NAME),
                type = c.getInt(CallStatsQuery.CACHED_NUMBER_TYPE),
                label = c.getString(CallStatsQuery.CACHED_NUMBER_LABEL),
                number = matchedNumber ?: c.getString(CallStatsQuery.NUMBER),
                normalizedNumber = c.getString(CallStatsQuery.CACHED_NORMALIZED_NUMBER),
                formattedNumber = c.getString(CallStatsQuery.CACHED_FORMATTED_NUMBER),
                photoId = c.getLong(CallStatsQuery.CACHED_PHOTO_ID),
                photoUri = null // We do not cache the photo URI.
            )
        }

        /**
         * A SIP address compared as one, else Android's own loose comparison of two phone numbers.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#phoneNumbersEqual
         */
        internal fun phoneNumbersEqual(number1: String?, number2: String?): Boolean {
            return if (isUriNumber(number1) || isUriNumber(number2)) {
                compareSipAddresses(number1, number2)
            } else {
                PhoneNumberUtils.compare(number1, number2)
            }
        }

        /** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isUriNumber */
        private fun isUriNumber(number: String?): Boolean = number != null && (number.contains("@") || number.contains("%40"))

        /** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#compareSipAddresses */
        private fun compareSipAddresses(number1: String?, number2: String?): Boolean {
            if (number1 == null || number2 == null) {
                return number1 == number2
            }

            val index1 = number1.indexOf('@')
            val userinfo1: String
            val rest1: String
            if (index1 != -1) {
                userinfo1 = number1.substring(0, index1)
                rest1 = number1.substring(index1)
            } else {
                userinfo1 = number1
                rest1 = ""
            }

            val index2 = number2.indexOf('@')
            val userinfo2: String
            val rest2: String
            if (index2 != -1) {
                userinfo2 = number2.substring(0, index2)
                rest2 = number2.substring(index2)
            } else {
                userinfo2 = number2
                rest2 = ""
            }

            return userinfo1 == userinfo2 && rest1.equals(rest2, ignoreCase = true)
        }
    }
}
