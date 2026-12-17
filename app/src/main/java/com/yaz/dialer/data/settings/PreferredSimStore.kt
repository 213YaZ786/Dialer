package com.yaz.dialer.data.settings

import android.content.Context
import android.os.UserManager
import android.telecom.PhoneAccountHandle
import androidx.annotation.WorkerThread
import com.yaz.dialer.core.common.writeTextAtomically
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One row of LineageOS Dialer's preferred_sim table (Apache-2.0), its columns named as PreferredSimFallbackContract's
 * PreferredSim names them: the contact's phone data row and the account to call it with.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimDatabaseHelper.java#onCreate
 */
@Serializable
data class PreferredSim(
    @SerialName(DATA_ID) val dataId: Long,
    @SerialName(PREFERRED_PHONE_ACCOUNT_COMPONENT_NAME) val componentName: String?,
    @SerialName(PREFERRED_PHONE_ACCOUNT_ID) val id: String?
) {
    companion object {
        const val DATA_ID = "data_id"
        const val PREFERRED_PHONE_ACCOUNT_COMPONENT_NAME = "preferred_phone_account_component_name"
        const val PREFERRED_PHONE_ACCOUNT_ID = "preferred_phone_account_id"
    }
}

// The file's one table, versioned as the model's database is (version 1).
@Serializable
private data class PreferredSimFile(val version: Int = 1, val preferred_sim: List<PreferredSim> = emptyList())

/**
 * The SIM remembered for a contact's number: LineageOS Dialer's PreferredSimDatabaseHelper and the query, update and
 * delete of its PreferredSimFallbackProvider, as the app's own private file. Kept as PrefixStore keeps the blocked
 * prefixes: plain JSON written atomically in the app's files, which are credential-protected storage. The table is read
 * once, at the first query off the main thread (the model's getReadableDatabase); before the first unlock nothing is
 * read or written (the file is out of reach then, and a table written empty over it would lose every choice).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimDatabaseHelper.java#onCreate
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredSimFallbackProvider.java#update
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/data/settings/PrefixStore.kt#PrefixStore
 * not ported: onUpgrade (version 1, empty as the model's)
 * not ported: getType, insert (a private file, not a provider; insert is unsupported in the model too)
 * not ported: checkReadContactsPermission, checkWriteContactsPermission (a private file: no other app reaches it, no caller to check)
 * not ported: PROJECTION_MAP, SQLiteQueryBuilder, AUTHORITY, CONTENT_URI, notifyChange (no provider; the count is a StateFlow)
 * not ported: delete with a selection (only the model's own package may; nothing here asks it)
 */
class PreferredSimStore(private val context: Context) {

    private val file = File(context.filesDir, "preferred_sim.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // The table, data id to its row: null until the first query reads it.
    @Volatile private var databaseHelper: MutableMap<Long, PreferredSim>? = null

    private val _count = MutableStateFlow(0)

    /** How many contacts have a SIM remembered, known once the table is read ([load]). */
    val count: StateFlow<Int> = _count.asStateFlow()

    /**
     * PreferredSimDatabaseHelper's onCreate, "create table if not exists": the table read from the file when it is
     * there, else empty; an unreadable file is an empty table, as PrefixStore's load falls back to its default.
     */
    @WorkerThread
    @Synchronized
    private fun onCreate(): MutableMap<Long, PreferredSim>? {
        databaseHelper?.let { return it }
        if (context.getSystemService(UserManager::class.java)?.isUserUnlocked == false) return null
        val rules = if (!file.exists()) emptyList() else {
            runCatching { json.decodeFromString<PreferredSimFile>(file.readText()).preferred_sim }.getOrDefault(emptyList())
        }
        val created = LinkedHashMap<Long, PreferredSim>()
        rules.forEach { created[it.dataId] = it }
        databaseHelper = created
        _count.value = created.size
        return created
    }

    /** Reads the table if it was not yet, for [count]. */
    @WorkerThread
    fun load() {
        onCreate()
    }

    /** The provider's query with "data_id = ?" and the account's two columns: the row, or null. */
    @WorkerThread
    @Synchronized
    fun query(dataId: String): PreferredSim? {
        val selectionArgs = dataId.toLongOrNull() ?: return null
        return onCreate()?.get(selectionArgs)
    }

    /**
     * The provider's update with "data_id = ?": the data id put in the values and the whole row replaced (SQLite's
     * replace inserts it when it is not there yet).
     */
    @WorkerThread
    @Synchronized
    fun update(dataId: String, phoneAccountHandle: PhoneAccountHandle) {
        val selectionArgs = dataId.toLongOrNull() ?: return
        val values = PreferredSim(selectionArgs, phoneAccountHandle.componentName.flattenToString(), phoneAccountHandle.id)
        val updated = onCreate() ?: return
        updated[selectionArgs] = values
        write(updated)
    }

    /**
     * The provider's delete on its CONTENT_URI with no selection, which clears all preferences ("Delete is only allowed
     * from dialer so simulator can wipe all preference"): the rows deleted.
     */
    @WorkerThread
    @Synchronized
    fun delete(): Int {
        val updated = onCreate() ?: return 0
        val deleted = updated.size
        updated.clear()
        write(updated)
        return deleted
    }

    private fun write(updated: Map<Long, PreferredSim>) {
        _count.value = updated.size
        runCatching { file.writeTextAtomically(json.encodeToString(PreferredSimFile(preferred_sim = updated.values.toList()))) }
    }
}
