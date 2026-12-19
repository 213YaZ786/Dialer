package com.yaz.dialer.core.call

import android.Manifest
import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.PhoneLookup
import android.provider.ContactsContract.RawContacts
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.text.TextUtils
import androidx.annotation.WorkerThread
import com.yaz.dialer.R
import com.yaz.dialer.core.dial.PrivateNames
import com.yaz.dialer.data.settings.PreferredSimStore

/**
 * SelectPhoneAccountDialogOptions as the worker builds it: whether "Remember this choice" shows (setCanSetDefault),
 * and the entries, each SIM enabled or not with its hint.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredAccountWorkerImpl.java#createDialogOptionsBuilder
 * not ported: setTitle, setSetDefaultLabel (the call screen's status says "Choose a SIM"; the label is R.string's)
 */
data class SelectPhoneAccountDialogOptions(val canSetDefault: Boolean, val entries: List<SimChoice>)

/**
 * LineageOS Dialer's PreferredAccountWorkerImpl (Apache-2.0): the SIM to call a number with, looked for in the
 * background. The number's data row first (PhoneLookup, only when it matches one row of a writable account), the
 * SIM remembered for it when that SIM is still there; else Telecom's default; else the chooser, with "Remember this
 * choice" only when a data row was found.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredAccountWorkerImpl.java#doInBackground
 * not ported: getVoicemailDialogOptions (a voicemail call reaches the call screen's chooser through Telecom as any call)
 * not ported: selectAccount (its background executor: CallStore runs [doInBackground] in a coroutine off the main thread)
 * not ported: useSuggestedSim, SimSuggestionComponent, SuggestionProvider.getHint (the model's suggestion provider is a stub)
 * not ported: isPreferredSimEnabled, getQuickContactIntent, METADATA_SUPPORTS_PREFERRED_SIM (the model asks whether the
 * system's Contacts app supports a preferred SIM in its own data rows; here the table is Dialer's own private file, so
 * it is always on, and no data row of Android's contacts is read or written for it)
 */
class PreferredAccountWorker(
    private val appContext: Context,
    private val store: PreferredSimStore,
    /** The accounts of the calls not disconnected, the model's ActiveCalls (CallStore#getActiveCalls). */
    private val activeCalls: () -> List<PhoneAccountHandle>
) {

    /**
     * Result of the query, the model's PreferredAccountWorker.Result: [selectedPhoneAccountHandle] the account to dial
     * with for the number, null if none can be auto selected; then [dialogOptions] is present to show the chooser for
     * the user to select. [dataId] is ContactsContract.Data#_ID of the row matching the number: if the preferred account
     * is to be set it is stored for this row.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/PreferredAccountWorker.java#Result
     * not ported: getSuggestion (the model's suggestion provider is a stub that never suggests)
     */
    data class Result(
        val selectedPhoneAccountHandle: PhoneAccountHandle?,
        val dialogOptions: SelectPhoneAccountDialogOptions?,
        val dataId: String?
    )

    @WorkerThread
    fun doInBackground(phoneNumber: String?, candidates: List<SimChoice>): Result {
        val dataId = getDataId(phoneNumber)
        if (dataId != null) {
            val preferred = getPreferredAccount(appContext, dataId)
            if (preferred != null) {
                return usePreferredSim(preferred, candidates, dataId)
            }
        }

        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#getDefaultOutgoingPhoneAccount
        val defaultPhoneAccount = runCatching {
            try {
                appContext.getSystemService(TelecomManager::class.java).getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
            } catch (e: SecurityException) {
                null
            }
        }.getOrNull()
        if (defaultPhoneAccount != null) {
            return useDefaultSim(defaultPhoneAccount, candidates, dataId)
        }

        return Result(null, createDialogOptionsBuilder(candidates, dataId), dataId)
    }

    private fun usePreferredSim(preferred: PhoneAccountHandle, candidates: List<SimChoice>, dataId: String): Result {
        return if (isSelectable(preferred)) {
            Result(preferred, null, dataId)
        } else {
            // preferred account not selectable
            Result(null, createDialogOptionsBuilder(candidates, dataId), dataId)
        }
    }

    private fun useDefaultSim(defaultPhoneAccount: PhoneAccountHandle, candidates: List<SimChoice>, dataId: String?): Result {
        return if (isSelectable(defaultPhoneAccount)) {
            Result(defaultPhoneAccount, null, null)
        } else {
            // global account not selectable
            Result(null, createDialogOptionsBuilder(candidates, dataId), null)
        }
    }

    fun createDialogOptionsBuilder(candidates: List<SimChoice>, dataId: String?): SelectPhoneAccountDialogOptions {
        val entries = candidates.map { entryBuilder ->
            if (isSelectable(entryBuilder.handle)) {
                entryBuilder
            } else {
                val activeCallLabel = getActiveCallLabel()
                entryBuilder.copy(
                    enabled = false,
                    hint = activeCallLabel?.let {
                        appContext.getString(R.string.pre_call_select_phone_account_hint_other_sim_in_use, it)
                    }
                )
            }
        }
        return SelectPhoneAccountDialogOptions(canSetDefault = dataId != null, entries = entries)
    }

    /**
     * The number's data row: none without READ_CONTACTS, for an empty number, for a row of an account type that cannot
     * be written (an empty type is treated as writable), or when the number matches rows of more than one data id.
     * A private person of the Contacts app (contact id -2, PrivateNames) is never remembered: no row then.
     */
    @WorkerThread
    private fun getDataId(phoneNumber: String?): String? {
        if (appContext.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            // missing READ_CONTACTS permission
            return null
        }

        if (TextUtils.isEmpty(phoneNumber)) {
            return null
        }
        if (PrivateNames.lookup(appContext, phoneNumber!!) != null) {
            return null
        }
        return runCatching {
            appContext.contentResolver.query(
                Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber)),
                arrayOf(PhoneLookup.DATA_ID),
                null,
                null,
                null
            )?.use { cursor ->
                val validAccountTypes = PreferredAccountUtil.getValidAccountTypes()
                var result: String? = null
                while (cursor.moveToNext()) {
                    val accountType = getAccountType(appContext.contentResolver, cursor.getLong(0))
                    if (accountType != null && accountType !in validAccountTypes) {
                        // Empty accountType is treated as writable: ignoring non-writable
                        continue
                    }
                    if (result != null && result != cursor.getString(0)) {
                        // lookup result not unique, ignoring
                        return@use null
                    }
                    result = cursor.getString(0)
                }
                result
            }
        }.getOrNull()
    }

    @WorkerThread
    private fun getAccountType(contentResolver: ContentResolver, dataId: Long): String? {
        val rawContactId = getRawContactId(contentResolver, dataId) ?: return null
        contentResolver.query(
            ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId),
            arrayOf(RawContacts.ACCOUNT_TYPE),
            null,
            null,
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                return null
            }
            return cursor.getString(0)
        }
        return null
    }

    @WorkerThread
    private fun getRawContactId(contentResolver: ContentResolver, dataId: Long): Long? {
        contentResolver.query(
            ContentUris.withAppendedId(Data.CONTENT_URI, dataId),
            arrayOf(Data.RAW_CONTACT_ID),
            null,
            null,
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) {
                return null
            }
            return cursor.getLong(0)
        }
        return null
    }

    @WorkerThread
    private fun getPreferredAccount(context: Context, dataId: String): PhoneAccountHandle? {
        val cursor = store.query(dataId) ?: return null
        return PreferredAccountUtil.getValidPhoneAccount(context, cursor.componentName, cursor.id)
    }

    /**
     * Most devices are DSDS (dual SIM dual standby) which only one SIM can have active calls at a time: with calls
     * going on, only their account is selectable.
     */
    private fun isSelectable(phoneAccountHandle: PhoneAccountHandle): Boolean {
        val activeCalls = activeCalls()
        if (activeCalls.isEmpty()) {
            return true
        }
        for (activeCall in activeCalls) {
            if (phoneAccountHandle == activeCall) {
                return true
            }
        }
        return false
    }

    private fun getActiveCallLabel(): String? {
        val activeCalls = activeCalls()
        if (activeCalls.isEmpty()) {
            // active calls no longer exist
            return null
        }
        val activeCall = activeCalls[0]
        val phoneAccount = runCatching {
            appContext.getSystemService(TelecomManager::class.java).getPhoneAccount(activeCall)
        }.getOrNull() ?: return null // phone account not found
        return phoneAccount.label?.toString()
    }
}

/**
 * Utilities for looking up and validating a preferred PhoneAccountHandle: LineageOS Dialer's PreferredAccountUtil
 * (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/PreferredAccountUtil.java#getValidPhoneAccount
 */
object PreferredAccountUtil {

    /** Validates that [componentNameString] and [idString] map to a SIM that is present on the device. */
    fun getValidPhoneAccount(context: Context, componentNameString: String?, idString: String?): PhoneAccountHandle? {
        if (TextUtils.isEmpty(componentNameString) || TextUtils.isEmpty(idString)) {
            // empty componentName or id
            return null
        }
        val componentName = ComponentName.unflattenFromString(componentNameString!!) ?: return null // cannot parse component name
        val phoneAccountHandle = PhoneAccountHandle(componentName, idString!!)
        if (isPhoneAccountValid(context, phoneAccountHandle)) {
            return phoneAccountHandle
        }
        return null
    }

    fun isPhoneAccountValid(context: Context, phoneAccountHandle: PhoneAccountHandle): Boolean =
        runCatching {
            context.getSystemService(TelephonyManager::class.java).createForPhoneAccountHandle(phoneAccountHandle) != null
        }.getOrDefault(false)

    /**
     * The account types known to have writable contacts, a light weight implementation of AccountTypeManager's
     * getAccountTypes. External accounts are not supported.
     */
    fun getValidAccountTypes(): Set<String> = (
        "com.google;" +
            "com.osp.app.signin;" +
            "com.android.exchange;" +
            "com.google.android.exchange;" +
            "com.google.android.gm.exchange"
        ).split(";").toSet()
}

/**
 * Records the selected preferred SIM: LineageOS Dialer's PreferredAccountRecorder (Apache-2.0), its write worker run
 * by the caller off the main thread.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/PreferredAccountRecorder.java#record
 * not ported: UserSelectionReporter, suggestion (the model's suggestion provider is a stub)
 * not ported: WritePreferredAccountWorkerInput, DialerExecutorComponent (CallStore's coroutine is the non-UI task)
 * not ported: number (only UserSelectionReporter reads it)
 */
class PreferredAccountRecorder(private val dataId: String?) {

    /** The result of the chooser's onPhoneAccountSelected: written only when "Remember this choice" was ticked. */
    @WorkerThread
    fun record(store: PreferredSimStore, selectedAccountHandle: PhoneAccountHandle, setDefault: Boolean) {
        if (dataId != null && setDefault) {
            // The model's WritePreferredAccountWorker: the row's component name and id, updated with "data_id = ?".
            store.update(dataId, selectedAccountHandle)
        }
    }
}
