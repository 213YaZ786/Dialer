package com.yaz.dialer.core.shortcuts

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.ContactsContract.Contacts
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import com.yaz.dialer.core.dial.Person
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Class to hold contact information: LineageOS Dialer's ContactEntry (Apache-2.0, The Android Open Source Project), the
 * fields the shortcuts read.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/list/ContactEntry.java#ContactEntry
 * The favourites' names are already in the display order the user chose (the phone book reads them so), as the
 * model's speed dial items are: the preferred display name is the primary one.
 * not ported: getPreferredDisplayName's ContactDisplayPreferences (the names come in the user's order already)
 */
internal class ContactEntry {
    /** Primary name for a Contact */
    var namePrimary: String? = null
    /** Alternative name for a Contact, e.g. last name first */
    var nameAlternative: String? = null

    var phoneNumber: String? = null
    var photoUri: Uri? = null
    var lookupUri: Uri? = null
    var lookupKey: String? = null
    var id: Long = 0

    fun getPreferredDisplayName(@Suppress("UNUSED_PARAMETER") context: Context): String = namePrimary.orEmpty()
}

/**
 * Refreshes launcher shortcuts from UI components using provided list of contacts. LineageOS Dialer's
 * ShortcutRefresher (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutRefresher.java#refresh
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutRefresher.java#speedDialUiItemsToContactEntries
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/ShortcutRefresher.java#RefreshWorker
 * Its DialerExecutor's executeSerial is a coroutine scope on one IO worker at a time (limitedParallelism(1)), nothing
 * kept running once the work is done.
 */
internal object ShortcutRefresher {

    private val serial = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** Asynchronously updates launcher shortcuts using the provided list of contacts. */
    @MainThread
    fun refresh(context: Context, contacts: List<ContactEntry>) {
        val worker = RefreshWorker(context.applicationContext)
        val copy = ArrayList(contacts)
        serial.launch { worker.doInBackground(copy) }
    }

    /**
     * The favourites as the model's speed dial items give them: the contact's id and name. The lookup key, which the
     * app's phone book does not keep, is read off the main thread (RefreshWorker.doInBackground).
     */
    fun speedDialUiItemsToContactEntries(items: List<Person>): List<ContactEntry> {
        val contactEntries = ArrayList<ContactEntry>()
        for (item in items) {
            val entry = ContactEntry()
            entry.id = item.id
            // SpeedDialUiItem name's are already configured for alternative display orders, so we don't
            // need to account for them in these entries.
            entry.namePrimary = item.name
            contactEntries.add(entry)
        }
        return contactEntries
    }

    private class RefreshWorker(private val context: Context) {

        @WorkerThread
        fun doInBackground(contacts: List<ContactEntry>) {
            // Each favourite's lookup key from Android's contacts (Contacts.getLookupUri of its row): the shortcut's
            // id. A contact gone since has none and gets no shortcut.
            for (entry in contacts) {
                if (entry.lookupKey == null && entry.id > 0) {
                    entry.lookupUri = runCatching {
                        Contacts.getLookupUri(context.contentResolver, ContentUris.withAppendedId(Contacts.CONTENT_URI, entry.id))
                    }.getOrNull()
                    entry.lookupKey = entry.lookupUri?.pathSegments?.getOrNull(2)
                }
            }

            // Only dynamic shortcuts are maintained from UI components. Pinned shortcuts are maintained
            // by RefreshShortcutsTask. This is because a pinned contact may not necessarily still be in the
            // favorites tiles, so refreshing it would require an additional database query. We don't want
            // to incur the cost of that extra database query every time the favorites tiles change.
            DynamicShortcuts(context, IconFactory(context)).refresh(contacts) // Blocking

            RefreshShortcutsTask.executeWhenDue(context)
        }
    }
}

/**
 * Class used to refresh dynamic shortcuts' icons and pinned shortcuts: LineageOS Dialer's RefreshShortcutsTask
 * (Apache-2.0), run by its PeriodicJobService once a day.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/RefreshShortcutsTask.java#execute
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/shortcuts/PeriodicJobService.java#REFRESH_PERIOD_MILLIS
 * Nothing runs in the background in our apps, so no job: its task rides on the favourites' refresh above, in the same
 * serial worker, at most once per REFRESH_PERIOD_MILLIS while the process lives.
 * not ported: PeriodicJobService, schedulePeriodicJob, cancelJob, onStartJob, onStopJob (a job scheduled in the background)
 * not ported: cancel (onStopJob's; no job to stop), jobFinished (the job's end)
 */
internal object RefreshShortcutsTask {

    private val REFRESH_PERIOD_MILLIS = TimeUnit.HOURS.toMillis(24)

    // The last run, SystemClock's elapsed time; null before the first in this process.
    private var lastRun: Long? = null

    @WorkerThread
    fun executeWhenDue(context: Context) {
        val now = SystemClock.elapsedRealtime()
        val last = lastRun
        if (last != null && now - last < REFRESH_PERIOD_MILLIS) {
            return
        }
        lastRun = now
        execute(context)
    }

    @WorkerThread
    fun execute(context: Context) {
        // Dynamic shortcuts are refreshed from the UI but icons can become stale, so update them
        // periodically.
        //
        // The reason that icons can become is stale is that there is no last updated timestamp for
        // pictures; there is only a last updated timestamp for the entire contact row, which changes
        // frequently (for example, when they are called their "times_contacted" is incremented).
        // Relying on such a spuriously updated timestamp would result in too frequent shortcut
        // updates, so instead we just allow the icon to become stale in the case that the contact's
        // photo is updated, and then rely on this task to periodically force update it.
        DynamicShortcuts(context, IconFactory(context)).updateIcons() // Blocking
        PinnedShortcuts(context).refresh() // Blocking
    }
}
