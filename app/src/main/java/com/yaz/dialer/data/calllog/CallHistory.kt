package com.yaz.dialer.data.calllog

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import androidx.annotation.WorkerThread
import androidx.core.content.ContextCompat
import com.yaz.dialer.core.call.MissedCallNotificationCanceller
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.helplines.SensitiveCallLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android's call log, the one store of the calls: read for Recents, followed
 * as it changes, and trimmed when the user deletes a line. Nothing is
 * copied anywhere.
 */
class CallHistory(private val context: Context, private val scope: CoroutineScope) {

    private val _entries = MutableStateFlow<List<CallEntry>>(emptyList())
    val entries: StateFlow<List<CallEntry>> = _entries.asStateFlow()

    /** False until the first read is back, so the screen does not say "no calls" too early. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private var watching = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    fun canRead(): Boolean = granted(Manifest.permission.READ_CALL_LOG)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Loads, and from then on follows the log. Does nothing without the permission. */
    fun refresh() {
        if (!canRead()) return
        if (!watching) {
            context.contentResolver.registerContentObserver(Calls.CONTENT_URI, true, observer)
            watching = true
        }
        scope.launch {
            _entries.value = withContext(Dispatchers.IO) { load() }
            _loaded.value = true
        }
    }

    /**
     * The missed calls are seen: their dots go, and so does the system's
     * missed call notification.
     */
    // MODIFY_PHONE_STATE is not declared: Telecom lets the default dialer make cancelMissedCallsNotification (TelecomManager's documentation).
    @android.annotation.SuppressLint("MissingPermission")
    fun markMissedSeen() {
        if (_entries.value.none { it.isNew && it.kind == CallKind.MISSED }) return
        scope.launch(Dispatchers.IO) {
            if (granted(Manifest.permission.WRITE_CALL_LOG)) {
                val seen = ContentValues().apply {
                    put(Calls.NEW, 0)
                    put(Calls.IS_READ, 1)
                }
                runCatching {
                    context.contentResolver.update(Calls.CONTENT_URI, seen, "${Calls.NEW} = 1 AND ${Calls.TYPE} = ?", arrayOf(Calls.MISSED_TYPE.toString()))
                }
            }
            // The app's missed call notices go with the dots (MissedCallNotificationCanceller.cancelAll).
            runCatching { MissedCallNotificationCanceller.cancelAll(context) }
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#cancelMissedCallsNotification
            runCatching {
                try {
                    context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
                } catch (e: SecurityException) {
                    android.util.Log.w("CallHistory", "TelecomManager.cancelMissedCalls called without permission.")
                }
            }
        }
    }

    /** Takes these calls out of the log. */
    fun delete(ids: Collection<Long>) {
        if (ids.isEmpty() || !granted(Manifest.permission.WRITE_CALL_LOG)) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                ids.chunked(200).forEach { chunk ->
                    context.contentResolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${chunk.joinToString(",")})", null)
                }
            }
        }
    }

    /**
     * Takes every call out of the log, once the user said yes to Recents' "Clear call history?". LineageOS Dialer's
     * ClearCallLogDialog, its positive button: CallLogNotificationsService.cancelAllMissedCalls(context), then
     * clearCallLogTask.executeSerial, which runs ClearCallLogWorker off the main thread.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/ClearCallLogDialog.java#ClearCallLogWorker
     * The work goes on in the app's scope, not the screen's, so it completes even if the user moves away from the
     * screen (Android's coroutines best practices, "an external scope").
     * https://developer.android.com/kotlin/coroutines/coroutines-best-practices
     */
    fun clearCallLog() {
        if (!granted(Manifest.permission.WRITE_CALL_LOG)) return
        cancelAllMissedCalls()
        scope.launch(Dispatchers.IO) { runCatching { ClearCallLogWorker(context).doInBackground() } }
    }

    /**
     * LineageOS Dialer's CallLogNotificationsService.cancelAllMissedCalls: its CancelAllMissedCallsWorker run on a
     * background thread, doInBackground(context) calling cancelAllMissedCallsBackground.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#cancelAllMissedCalls
     */
    fun cancelAllMissedCalls() {
        scope.launch(Dispatchers.IO) { runCatching { cancelAllMissedCallsBackground() } }
    }

    /**
     * CallLogNotificationsService.cancelAllMissedCallsBackground: the app's missed call notification cancelled
     * (MissedCallNotificationCanceller.cancelAll), then Telecom's
     * count of missed calls reset (TelecomUtil.cancelMissedCallsNotification), as the app's CallActionReceiver.clearMissed.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#cancelAllMissedCallsBackground
     * not ported: markAllMissedCallsInCallLogAsRead (the rows are deleted right after by ClearCallLogWorker)
     */
    // MODIFY_PHONE_STATE is not declared: Telecom lets the default dialer make cancelMissedCallsNotification (TelecomManager's documentation).
    @android.annotation.SuppressLint("MissingPermission")
    @WorkerThread
    private fun cancelAllMissedCallsBackground() {
        MissedCallNotificationCanceller.cancelAll(context)
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#cancelMissedCallsNotification
        try {
            context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
        } catch (e: SecurityException) {
            android.util.Log.w("CallHistory", "TelecomManager.cancelMissedCalls called without permission.")
        }
    }

    private fun load(): List<CallEntry> = runCatching {
        // BLOCK_REASON and CALL_SCREENING_COMPONENT_NAME are written by Telecom for a call it turned
        // away (AOSP Telecom CallScreeningServiceFilter.disallowCall and CallLogManager), as the
        // LineageOS Dialer reads them for a blocked call.
        // PHONE_ACCOUNT_ID, FEATURES and VIA_NUMBER after them, as LineageOS's CallLogQuery reads them beside
        // PHONE_ACCOUNT_COMPONENT_NAME: the row's account label and marks (Recents' LastCallBubble).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/CallLogQuery.java#PROJECTION
        val columns = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.DURATION,
            Calls.NEW, Calls.GEOCODED_LOCATION, Calls.NUMBER_PRESENTATION, Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            Calls.BLOCK_REASON, Calls.CALL_SCREENING_COMPONENT_NAME, Calls.PHONE_ACCOUNT_ID, Calls.FEATURES,
            Calls.VIA_NUMBER
        )
        // A helpline's rows taken out of the log first (SensitiveCallLog, CallLogManager#okayToLogCall's test), and left
        // out of what is shown even when the delete is refused, so none flashes in Recents.
        val sensitiveIds = SensitiveCallLog.deleteSensitiveCalls(context)
        val uri = Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, LIMIT.toString()).build()
        context.contentResolver.query(uri, columns, null, null, "${Calls.DATE} DESC")?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getLong(0) in sensitiveIds) continue
                    val kind = when (c.getInt(3)) {
                        Calls.OUTGOING_TYPE -> CallKind.OUTGOING
                        Calls.MISSED_TYPE -> CallKind.MISSED
                        Calls.REJECTED_TYPE -> CallKind.REJECTED
                        Calls.BLOCKED_TYPE -> CallKind.BLOCKED
                        Calls.VOICEMAIL_TYPE -> CallKind.VOICEMAIL
                        else -> CallKind.INCOMING
                    }
                    val number = c.getString(1).orEmpty()
                    add(
                        CallEntry(
                            id = c.getLong(0),
                            number = number,
                            cachedName = c.getString(2)?.takeIf { it.isNotBlank() },
                            kind = kind,
                            date = c.getLong(4),
                            duration = c.getLong(5),
                            isNew = c.getInt(6) == 1,
                            location = c.getString(7)?.takeIf { it.isNotBlank() },
                            hidden = c.getInt(8) != Calls.PRESENTATION_ALLOWED || number.isBlank(),
                            encrypted = com.yaz.dialer.core.call.EncryptedCalls.isEncrypted(context, c.getString(9)),
                            blockReason = if (kind == CallKind.BLOCKED) c.getInt(10) else 0,
                            screenedBy = android.content.ComponentName.unflattenFromString(c.getString(11).orEmpty())?.packageName,
                            // CallLogAdapter's loadData: details.accountComponentName, accountId, features, viaNumber.
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogAdapter.java#L800-L815
                            accountComponentName = c.getString(9),
                            accountId = c.getString(12),
                            features = c.getInt(13),
                            viaNumber = c.getString(14)
                        )
                    )
                }
            }
        }
    }.getOrNull().orEmpty()

    private companion object {
        /** About a year of calls for most people; older ones stay in the log, unseen here. */
        const val LIMIT = 1000
    }
}

/**
 * LineageOS Dialer's ClearCallLogWorker (Apache-2.0, The Android Open Source Project, The LineageOS Project): every row
 * of Android's call log deleted, then the change told to whoever follows the log (CallHistory's observer reads it
 * again, empty). Called off the main thread ([CallHistory.clearCallLog]), as the model's doInBackground.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/ClearCallLogDialog.java#ClearCallLogWorker
 * not ported: getCachedNumberLookupService, clearAllCacheEntries (PhoneNumberCache keeps the answers of an outside
 * lookup service; Dialer asks none, and the only names it holds, PrivateNames, come from the Contacts app, not the log)
 */
class ClearCallLogWorker(private val appContext: Context) {

    @WorkerThread
    fun doInBackground() {
        appContext.contentResolver.delete(Calls.CONTENT_URI, null, null)
        appContext.contentResolver.notifyChange(Calls.CONTENT_URI, null)
    }
}
