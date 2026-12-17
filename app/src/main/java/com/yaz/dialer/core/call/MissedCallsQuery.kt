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
 * limitations under the License.
 */

package com.yaz.dialer.core.call

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import android.text.TextUtils
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import androidx.core.os.UserManagerCompat
import com.yaz.dialer.R
import com.yaz.dialer.core.dial.ContactLookup
import com.yaz.dialer.core.dial.Numbers
import com.yaz.dialer.core.helplines.SensitiveCallLog
import com.yaz.dialer.data.calllog.TelecomUtil

/**
 * Helper class operating on call log notifications. LineageOS Dialer's CallLogNotificationsQueryHelper, ported as it
 * is: the new missed calls read from Android's call log, marked read there, and the name shown for each.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsQueryHelper.java#getNewMissedCalls
 * Its ContactInfoHelper is the app's ContactLookup (Android's contacts, then the Contacts app's private names), its
 * GeoUtil.getCurrentCountryIso the app's Numbers.countryIso, its PhoneNumberHelper.formatNumber Numbers.format.
 * not ported: getNewVoicemails (no voicemail notices here: visual voicemail depends on carriers, Dialer's CLAUDE.md)
 * not ported: queryUnreadVoicemail (the same: no voicemail notices)
 * not ported: Selection (its builder written out as the SQL it produces, the VOICEMAIL_TYPE clause left out)
 * not ported: userType and the work title (ContactLookup asks Android's personal contacts only,
 * PhoneLookup.CONTENT_FILTER_URI, never the work profile's)
 */
class CallLogNotificationsQueryHelper internal constructor(
    private val context: Context,
    private val newCallsQuery: NewCallsQuery,
    private val currentCountryIso: String,
) {

    internal fun getNewCallsQuery(): NewCallsQuery = newCallsQuery

    /**
     * Get all missed calls with the "new" flag set to 1.
     *
     * @return A list of NewCall objects where each object represents a new missed call.
     */
    fun getNewMissedCalls(): MutableList<NewCall>? = newCallsQuery.query(Calls.MISSED_TYPE)

    /**
     * Given a number and number information (presentation and country ISO), get the best name for display. If the name
     * is empty but we have a special presentation, display that. Otherwise attempt to look it up in the database or
     * the cache. If that fails, fall back to displaying the number.
     */
    fun getName(number: String?, numberPresentation: Int, countryIso: String?): String =
        getContactInfo(number, numberPresentation, countryIso).name.orEmpty()

    /**
     * Given a number and number information (presentation and country ISO), get [ContactInfo]. If the name is empty
     * but we have a special presentation, display that. Otherwise attempt to look it up in the cache. If that fails,
     * fall back to displaying the number.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsQueryHelper.java#getContactInfo
     * Step 2 runs once the user is unlocked: before the first unlock Android's contacts and the Contacts app's private
     * names sit in credential storage, so the notice shows only what the model shows then, no name.
     */
    @WorkerThread
    fun getContactInfo(number: String?, numberPresentation: Int, countryIso: String?): ContactInfo {
        val countryIso = countryIso ?: currentCountryIso

        val number = number ?: ""
        val contactInfo = ContactInfo()
        contactInfo.number = number
        contactInfo.formattedNumber = if (number.isEmpty()) "" else Numbers.format(context, number)
        // contactInfo.normalizedNumber is not PhoneNumberUtils.normalizeNumber. Read ContactInfo.
        contactInfo.normalizedNumber = PhoneNumberUtils.formatNumberToE164(number, countryIso.uppercase())

        // 1. Special number representation.
        contactInfo.name = getDisplayName(context, number, numberPresentation, false).toString()
        if (!TextUtils.isEmpty(contactInfo.name)) {
            return contactInfo
        }

        // 2. Look it up in the cache.
        val cachedContactInfo = if (UserManagerCompat.isUserUnlocked(context)) lookupNumber(number, countryIso) else null

        if (cachedContactInfo != null && !TextUtils.isEmpty(cachedContactInfo.name)) {
            return cachedContactInfo
        }

        if (!TextUtils.isEmpty(contactInfo.formattedNumber)) {
            // 3. If we cannot lookup the contact, use the formatted number instead.
            contactInfo.name = contactInfo.formattedNumber
        } else if (!TextUtils.isEmpty(number)) {
            // 4. If number can't be formatted, use number.
            contactInfo.name = number
        } else {
            // 5. Otherwise, it's unknown number.
            contactInfo.name = context.resources.getString(R.string.unknown)
        }
        return contactInfo
    }

    /**
     * Returns the contact information for the given number. ContactInfoHelper's lookupNumber: Android's contacts by
     * PhoneLookup (lookupContactFromUri, its name, lookup key and photo), then the app's ContactLookup for what
     * PhoneLookup misses (the same last nine digits, the Contacts app's private names), else an empty contact info
     * for the number.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/ContactInfoHelper.java#lookupNumber
     * not ported: the SIP branch and getUsernameFromUriNumber (ContactLookup asks by number), directoryId and
     * lookupNumberInRemoteDirectory (no remote directories asked)
     */
    @WorkerThread
    fun lookupNumber(number: String, countryIso: String): ContactInfo? {
        if (TextUtils.isEmpty(number)) {
            return null
        }
        // Look for a contact that has the given phone number.
        val info = lookupContactFromUri(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)))
        if (info != null && info !== ContactInfo.EMPTY) {
            return info
        }
        // Did not find a matching contact: the app's own lookup, then an empty contact info for the number.
        val name = ContactLookup.nameOf(context, number)
        val updatedInfo = createEmptyContactInfoForNumber(number, countryIso)
        updatedInfo.name = name
        return updatedInfo
    }

    private fun createEmptyContactInfoForNumber(number: String, countryIso: String): ContactInfo {
        val contactInfo = ContactInfo()
        contactInfo.number = number
        contactInfo.formattedNumber = Numbers.format(context, number)
        contactInfo.normalizedNumber = PhoneNumberUtils.formatNumberToE164(number, countryIso.uppercase())
        return contactInfo
    }

    /**
     * Looks up a contact using the given URI. It returns null if an error occurs, [ContactInfo.EMPTY] if no matching
     * contact is found, or the [ContactInfo] for the given contact.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/ContactInfoHelper.java#lookupContactFromUri
     * not ported: updateCursorToMatchContactLookupUri, fillAdditionalContactInfo (the first row is taken, as
     * ContactLookup does; no label or type is shown in the notice)
     */
    private fun lookupContactFromUri(uri: Uri?): ContactInfo? {
        if (uri == null) {
            return null
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return ContactInfo.EMPTY
        }
        return runCatching {
            context.contentResolver.query(uri, PHONE_LOOKUP_PROJECTION, null, null, null)?.use { phoneLookupCursor ->
                if (!phoneLookupCursor.moveToFirst()) {
                    return@use ContactInfo.EMPTY
                }
                val lookupKey = phoneLookupCursor.getString(2)
                createPhoneLookupContactInfo(phoneLookupCursor, lookupKey)
            }
        }.getOrNull()
    }

    // ContactInfoHelper#createPhoneLookupContactInfo, for the columns the notice and the call's notification use: its
    // lookupUri from the contact's id and lookup key, its userType as ContactsUtils#determineUserType gives it for a
    // contact id with no directory (work when Android's contacts say the id is the work profile's).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/ContactInfoHelper.java#createPhoneLookupContactInfo
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/ContactsUtils.java#determineUserType
    // not ported: determineUserType's directoryId branch (PhoneLookup gives no directory here)
    private fun createPhoneLookupContactInfo(phoneLookupCursor: Cursor, lookupKey: String?): ContactInfo {
        val info = ContactInfo()
        val contactId = phoneLookupCursor.getLong(PERSON_ID)
        info.lookupKey = lookupKey
        info.lookupUri = runCatching { Contacts.getLookupUri(contactId, lookupKey) }.getOrNull()
        info.name = phoneLookupCursor.getString(0)
        info.number = phoneLookupCursor.getString(3)
        info.photoUri = phoneLookupCursor.getString(1)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        info.formattedNumber = null
        info.userType =
            if (contactId != 0L && Contacts.isEnterpriseContactId(contactId)) ContactInfo.USER_TYPE_WORK else ContactInfo.USER_TYPE_CURRENT
        return info
    }

    /** Allows determining the new calls for which a notification should be generated. */
    interface NewCallsQuery {

        /** Returns the new calls of a certain type for which a notification should be generated. */
        fun query(type: Int): MutableList<NewCall>?

        /**
         * Returns the new calls of a certain type for which a notification should be generated.
         *
         * @param thresholdMillis New calls added before this timestamp will be considered old, or [NO_THRESHOLD] if
         * threshold is not checked.
         */
        fun query(type: Int, thresholdMillis: Long): MutableList<NewCall>?

        companion object {
            const val NO_THRESHOLD = Long.MAX_VALUE
        }
    }

    /** Information about a new missed call. */
    class NewCall(
        val callsUri: Uri,
        val voicemailUri: Uri?,
        val number: String?,
        val numberPresentation: Int,
        val accountComponentName: String?,
        val accountId: String?,
        val countryIso: String?,
        val dateMs: Long,
    )

    /**
     * Default implementation of [NewCallsQuery] that looks up the list of new calls to notify about in the call log.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsQueryHelper.java#DefaultNewCallsQuery
     */
    private class DefaultNewCallsQuery(private val context: Context, private val contentResolver: ContentResolver) : NewCallsQuery {

        override fun query(type: Int): MutableList<NewCall>? = query(type, NewCallsQuery.NO_THRESHOLD)

        override fun query(type: Int, thresholdMillis: Long): MutableList<NewCall>? {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "no READ_CALL_LOG permission, returning null for calls lookup.")
                return null
            }
            // A call is "new" when:
            // NEW is 1. usually set when a new row is inserted
            // TYPE matches the query type.
            // IS_READ is not 1. A call might be backed up and restored, so it will be "new" to the
            //   call log, but the user has already read it on another device.
            var selection = "(${Calls.NEW} = 1) AND (${Calls.TYPE} = ?) AND (${Calls.IS_READ} IS NOT 1)"
            val selectionArgs = mutableListOf(type.toString())

            if (thresholdMillis != NewCallsQuery.NO_THRESHOLD) {
                selection += " AND ((${Calls.DATE} IS NULL) OR (${Calls.DATE} >= ?))"
                selectionArgs += thresholdMillis.toString()
            }
            return try {
                contentResolver.query(
                    Calls.CONTENT_URI_WITH_VOICEMAIL,
                    PROJECTION,
                    selection,
                    selectionArgs.toTypedArray(),
                    Calls.DEFAULT_SORT_ORDER
                )?.use { cursor ->
                    val newCalls = mutableListOf<NewCall>()
                    // A helpline's call is never notified: the row Telecom's CallLogManager#okayToLogCall would not have
                    // written is left out (SensitiveCallLog), as if it were not in the log.
                    val sensitiveCallLog = SensitiveCallLog(context)
                    while (cursor.moveToNext()) {
                        val newCall = createNewCallsFromCursor(cursor)
                        val accountHandle = TelecomUtil.composePhoneAccountHandle(newCall.accountComponentName, newCall.accountId)
                        if (sensitiveCallLog.okayToLogCall(accountHandle, newCall.number)) {
                            newCalls.add(newCall)
                        }
                    }
                    newCalls
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "exception when querying Contacts Provider for calls lookup")
                null
            }
        }

        /** Returns an instance of [NewCall] created by using the values of the cursor. */
        private fun createNewCallsFromCursor(cursor: Cursor): NewCall {
            val voicemailUriString = cursor.getString(VOICEMAIL_URI_COLUMN_INDEX)
            val callsUri = ContentUris.withAppendedId(Calls.CONTENT_URI_WITH_VOICEMAIL, cursor.getLong(ID_COLUMN_INDEX))
            val voicemailUri = voicemailUriString?.let(Uri::parse)
            return NewCall(
                callsUri,
                voicemailUri,
                cursor.getString(NUMBER_COLUMN_INDEX),
                cursor.getInt(NUMBER_PRESENTATION_COLUMN_INDEX),
                cursor.getString(PHONE_ACCOUNT_COMPONENT_NAME_COLUMN_INDEX),
                cursor.getString(PHONE_ACCOUNT_ID_COLUMN_INDEX),
                cursor.getString(COUNTRY_ISO_COLUMN_INDEX),
                cursor.getLong(DATE_COLUMN_INDEX)
            )
        }

        companion object {
            private val PROJECTION = arrayOf(
                Calls._ID,
                Calls.NUMBER,
                Calls.VOICEMAIL_URI,
                Calls.NUMBER_PRESENTATION,
                Calls.PHONE_ACCOUNT_COMPONENT_NAME,
                Calls.PHONE_ACCOUNT_ID,
                Calls.COUNTRY_ISO,
                Calls.DATE
            )

            private const val ID_COLUMN_INDEX = 0
            private const val NUMBER_COLUMN_INDEX = 1
            private const val VOICEMAIL_URI_COLUMN_INDEX = 2
            private const val NUMBER_PRESENTATION_COLUMN_INDEX = 3
            private const val PHONE_ACCOUNT_COMPONENT_NAME_COLUMN_INDEX = 4
            private const val PHONE_ACCOUNT_ID_COLUMN_INDEX = 5
            private const val COUNTRY_ISO_COLUMN_INDEX = 6
            private const val DATE_COLUMN_INDEX = 7
        }
    }

    companion object {
        private const val TAG = "CallLogNotifications"

        // PhoneQuery.getPhoneLookupProjection, for the columns the notice uses.
        private val PHONE_LOOKUP_PROJECTION = arrayOf(
            PhoneLookup.DISPLAY_NAME,
            PhoneLookup.PHOTO_URI,
            PhoneLookup.LOOKUP_KEY,
            PhoneLookup.NUMBER,
            PhoneLookup.CONTACT_ID,
        )

        // PhoneQuery.PERSON_ID, the contact's id, last here so the columns above keep their places.
        private const val PERSON_ID = 4

        /** Returns an instance of [CallLogNotificationsQueryHelper]. */
        fun getInstance(context: Context): CallLogNotificationsQueryHelper {
            val contentResolver = context.contentResolver
            val countryIso = Numbers.countryIso(context)
            return CallLogNotificationsQueryHelper(context, createNewCallsQuery(context, contentResolver), countryIso)
        }

        fun markAllMissedCallsInCallLogAsRead(context: Context) {
            markMissedCallsInCallLogAsRead(context, null)
        }

        fun markSingleMissedCallInCallLogAsRead(context: Context, callUri: Uri?) {
            if (callUri == null) {
                Log.e(TAG, "call URI is null, unable to mark call as read")
            } else {
                markMissedCallsInCallLogAsRead(context, callUri)
            }
        }

        /**
         * If callUri is null then calls with a matching callUri are marked as read, otherwise all calls are marked as
         * read.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsQueryHelper.java#markMissedCallsInCallLogAsRead
         */
        @WorkerThread
        private fun markMissedCallsInCallLogAsRead(context: Context, callUri: Uri?) {
            if (!UserManagerCompat.isUserUnlocked(context)) {
                Log.e(TAG, "locked")
                return
            }
            if (!hasPermission(context, Manifest.permission.CALL_PHONE)) {
                Log.e(TAG, "no phone permission")
                return
            }
            if (!hasPermission(context, Manifest.permission.WRITE_CALL_LOG)) {
                Log.e(TAG, "no call log write permission")
                return
            }

            val values = ContentValues()
            values.put(Calls.NEW, 0)
            values.put(Calls.IS_READ, 1)
            val where = StringBuilder()
            where.append(Calls.NEW)
            where.append(" = 1 AND ")
            where.append(Calls.TYPE)
            where.append(" = ?")
            try {
                context.contentResolver.update(
                    callUri ?: Calls.CONTENT_URI,
                    values,
                    where.toString(),
                    arrayOf(Calls.MISSED_TYPE.toString())
                )
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "contacts provider update command failed")
            } catch (e: SecurityException) {
                Log.e(TAG, "contacts provider update command refused")
            }
        }

        /** Create a new instance of [NewCallsQuery]. */
        fun createNewCallsQuery(context: Context, contentResolver: ContentResolver): NewCallsQuery =
            DefaultNewCallsQuery(context.applicationContext, contentResolver)

        private fun hasPermission(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        /**
         * Returns the string to display for the given phone number if there is no matching contact.
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneNumberDisplayUtil.java#getDisplayName
         * not ported: getDisplayNumber (the call log's, not the notice's)
         * not ported: getTtsSpannableLtrNumber (the notice wraps its own text)
         */
        fun getDisplayName(context: Context, number: CharSequence?, presentation: Int, isVoicemail: Boolean): CharSequence {
            val presentationString = getNameForPresentation(context, presentation)
            if (presentationString != null) {
                return presentationString
            }
            if (isVoicemail) {
                return context.resources.getString(R.string.voicemail_string)
            }
            if (isLegacyUnknownNumbers(number)) {
                return context.resources.getString(R.string.unknown)
            }
            return ""
        }

        /** Returns the string associated with the given presentation. */
        fun getNameForPresentation(appContext: Context, presentation: Int): String? = when (presentation) {
            Calls.PRESENTATION_UNKNOWN -> appContext.resources.getString(R.string.unknown)
            Calls.PRESENTATION_RESTRICTED -> appContext.resources.getString(R.string.private_num_non_verizon)
            Calls.PRESENTATION_PAYPHONE -> appContext.resources.getString(R.string.payphone)
            else -> null
        }

        // PhoneNumberHelper's LEGACY_UNKNOWN_NUMBERS and isLegacyUnknownNumbers.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isLegacyUnknownNumbers
        private val LEGACY_UNKNOWN_NUMBERS = setOf("-1", "-2", "-3")

        fun isLegacyUnknownNumbers(number: CharSequence?): Boolean =
            number != null && LEGACY_UNKNOWN_NUMBERS.contains(number.toString())

        /**
         * PhoneNumberHelper's isUriNumber. Note we allow either "@" or "%40" to indicate a URI, in case the passed-in
         * string is URI-escaped. (Neither "@" nor "%40" will ever be found in a legal PSTN number.)
         * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isUriNumber
         */
        fun isUriNumber(number: String?): Boolean = number != null && (number.contains("@") || number.contains("%40"))
    }
}

/**
 * What the notice shows of a caller: LineageOS Dialer's phonenumbercache ContactInfo, the fields the notice reads.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/ContactInfoHelper.java#createPhoneLookupContactInfo
 */
class ContactInfo {
    var lookupUri: Uri? = null
    var lookupKey: String? = null
    var name: String? = null
    var number: String? = null
    var formattedNumber: String? = null
    var normalizedNumber: String? = null
    var photoUri: Uri? = null
    var userType: Long = USER_TYPE_CURRENT

    companion object {
        val EMPTY = ContactInfo()

        // ContactsUtils' USER_TYPE_CURRENT and USER_TYPE_WORK.
        const val USER_TYPE_CURRENT = 0L
        const val USER_TYPE_WORK = 1L
    }
}
