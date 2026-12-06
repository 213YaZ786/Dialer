package com.yaz.dialer.core.shortcuts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import android.net.Uri
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import android.text.TextUtils
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Reports outgoing calls as shortcut usage.
 *
 * Note that all outgoing calls are considered shortcut usage, no matter where they are initiated from (i.e. from
 * anywhere in the dialer app, or even from other apps).
 *
 * This allows launcher applications to provide users with shortcut suggestions, even if the user isn't already using
 * shortcuts.
 *
 * LineageOS Dialer's ShortcutUsageReporter (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutUsageReporter.java#onOutgoingCallAdded
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutUsageReporter.java#Task
 * Its Task's single thread executor is a coroutine on the IO dispatcher, which keeps no thread of its own.
 * not ported: handler (the Task's main thread Handler, which the model never uses)
 */
internal object ShortcutUsageReporter {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Called when an outgoing call is added to the call list in order to report outgoing calls as shortcut usage.
     * This should be called exactly once for each outgoing call.
     *
     * Asynchronously queries the contacts database for the contact's lookup key which corresponds to the provided
     * phone number, and uses that to report shortcut usage.
     *
     * @param context used to access ShortcutManager system service
     * @param phoneNumber the phone number being called
     */
    @MainThread
    fun onOutgoingCallAdded(context: Context, phoneNumber: String?) {
        if (TextUtils.isEmpty(phoneNumber)) {
            return
        }

        Task(context.applicationContext).execute(checkNotNull(phoneNumber))
    }

    private class Task(private val context: Context) {

        /** @param phoneNumber non-empty phone number */
        fun execute(phoneNumber: String) {
            scope.launch {
                val lookupKey = queryForLookupKey(phoneNumber)
                if (!TextUtils.isEmpty(lookupKey)) {
                    val shortcutManager = context.getSystemService(ShortcutManager::class.java)

                    // Note: There may not currently exist a shortcut with the provided key, but it is logged
                    // anyway, so that launcher applications at least have the information should the shortcut
                    // be created in the future.
                    shortcutManager.reportShortcutUsed(lookupKey)
                }
            }
        }

        @WorkerThread
        fun queryForLookupKey(phoneNumber: String): String? {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return null
            }

            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber))
            context.contentResolver.query(uri, arrayOf(Contacts.LOOKUP_KEY), null, null, null).use { cursor ->
                if (cursor == null || !cursor.moveToNext()) {
                    return null // No contact for dialed number
                }
                // Arbitrarily use first result.
                return cursor.getString(cursor.getColumnIndexOrThrow(Contacts.LOOKUP_KEY))
            }
        }
    }
}
