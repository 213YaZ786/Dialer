package com.yaz.dialer

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.PreferredAccountRecorder
import com.yaz.dialer.core.call.PreferredAccountWorker
import com.yaz.dialer.core.call.SimChoice
import com.yaz.dialer.data.settings.PreferredSimStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 81, LineageOS Dialer's PreferredAccountWorkerImpl#doInBackground and PreferredAccountRecorder#record
 * (Apache-2.0) on Android's classes: the number's data row read through ContactsContract's PhoneLookup, Data and
 * RawContacts as the model queries them (a provider answering those three, as CallScreenshotTest's TestContacts answers
 * PhoneLookup), the SIM validated by TelephonyManager#createForPhoneAccountHandle (Robolectric's
 * setTelephonyManagerForHandle), the table in the app's files.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/impl/PreferredAccountWorkerImpl.java#doInBackground
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/preferredsim/PreferredAccountRecorder.java#record
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class PreferredAccountWorkerTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val service = ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService")
    private val sim1 = PhoneAccountHandle(service, "1")
    private val sim2 = PhoneAccountHandle(service, "2")
    private val candidates = listOf(SimChoice(sim1, "Orange"), SimChoice(sim2, "Free"))

    /** One phone data row: its number, its id, its raw contact and that raw contact's account type. */
    data class Row(val number: String, val dataId: Long, val rawContactId: Long, val accountType: String?)

    class TestContacts : ContentProvider() {
        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val columns = projection ?: emptyArray()
            val cursor = MatrixCursor(columns)
            val path = uri.pathSegments
            when (path.firstOrNull()) {
                "phone_lookup" -> rows.filter { it.number == uri.lastPathSegment }.forEach { row ->
                    cursor.addRow(columns.map { if (it == ContactsContract.PhoneLookup.DATA_ID) row.dataId else null })
                }
                "data" -> rows.filter { it.dataId.toString() == path.getOrNull(1) }.take(1).forEach { row ->
                    cursor.addRow(columns.map { if (it == ContactsContract.Data.RAW_CONTACT_ID) row.rawContactId else null })
                }
                "raw_contacts" -> rows.filter { it.rawContactId.toString() == path.getOrNull(1) }.take(1).forEach { row ->
                    cursor.addRow(columns.map { if (it == ContactsContract.RawContacts.ACCOUNT_TYPE) row.accountType else null })
                }
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

        companion object {
            val rows = mutableListOf<Row>()
        }
    }

    @Before
    fun contacts() {
        TestContacts.rows.clear()
        // Ada: one local contact (no account type, writable). Bob and Bea share a number. Wanda's only row is of an
        // account that cannot be written (a messaging app's).
        TestContacts.rows += Row("0612345678", 11L, 101L, null)
        TestContacts.rows += Row("0699999999", 21L, 201L, "com.google")
        TestContacts.rows += Row("0699999999", 22L, 202L, null)
        TestContacts.rows += Row("0677777777", 31L, 301L, "com.whatsapp")
        Robolectric.buildContentProvider(TestContacts::class.java).create(ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    /** [handle] a SIM present on the phone, as TelephonyManager answers for it. */
    private fun present(handle: PhoneAccountHandle) {
        val telephony = app.getSystemService(TelephonyManager::class.java)
        shadowOf(telephony).setTelephonyManagerForHandle(handle, telephony)
    }

    private fun worker(store: PreferredSimStore, activeCalls: List<PhoneAccountHandle> = emptyList()) =
        PreferredAccountWorker(app, store) { activeCalls }

    @Test
    fun aRememberedSimStillThereIsSelectedSilently() {
        val store = PreferredSimStore(app)
        store.update("11", sim2)
        present(sim2)
        val result = worker(store).doInBackground("0612345678", candidates)
        assertEquals(sim2, result.selectedPhoneAccountHandle)
        assertNull(result.dialogOptions)
        assertEquals("11", result.dataId)
    }

    @Test
    fun aRememberedSimNoLongerThereGivesTheChooserWithTheBox() {
        val store = PreferredSimStore(app)
        store.update("11", sim2)
        val result = worker(store).doInBackground("0612345678", candidates)
        assertNull(result.selectedPhoneAccountHandle)
        assertTrue(result.dialogOptions!!.canSetDefault)
        assertEquals(candidates, result.dialogOptions!!.entries)
        assertEquals("11", result.dataId)
    }

    @Test
    fun aRememberedSimNotSelectableDuringAnotherCallGivesTheChooser() {
        val store = PreferredSimStore(app)
        store.update("11", sim2)
        present(sim2)
        val result = worker(store, activeCalls = listOf(sim1)).doInBackground("0612345678", candidates)
        assertNull(result.selectedPhoneAccountHandle)
        val entries = result.dialogOptions!!.entries
        assertTrue(entries[0].enabled)
        assertFalse(entries[1].enabled)
    }

    @Test
    fun aNumberOfTwoContactsGivesTheChooserWithoutTheBox() {
        val result = worker(PreferredSimStore(app)).doInBackground("0699999999", candidates)
        assertNull(result.dataId)
        assertFalse(result.dialogOptions!!.canSetDefault)
    }

    @Test
    fun aContactOfAnAccountThatCannotBeWrittenGetsNoBox() {
        val result = worker(PreferredSimStore(app)).doInBackground("0677777777", candidates)
        assertNull(result.dataId)
        assertFalse(result.dialogOptions!!.canSetDefault)
    }

    @Test
    fun anUnknownOrHiddenNumberGetsNoBox() {
        for (number in listOf("0600000000", null, "")) {
            val result = worker(PreferredSimStore(app)).doInBackground(number, candidates)
            assertNull(result.dataId)
            assertFalse(result.dialogOptions!!.canSetDefault)
        }
    }

    @Test
    fun withoutReadContactsNoBox() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        val result = worker(PreferredSimStore(app)).doInBackground("0612345678", candidates)
        assertNull(result.dataId)
        assertFalse(result.dialogOptions!!.canSetDefault)
    }

    @Test
    fun recordWritesOnlyWhenTicked() {
        val store = PreferredSimStore(app)
        PreferredAccountRecorder("11").record(store, sim1, setDefault = false)
        assertNull(store.query("11"))
        PreferredAccountRecorder(null).record(store, sim1, setDefault = true)
        assertEquals(0, store.count.value)
        PreferredAccountRecorder("11").record(store, sim1, setDefault = true)
        val row = store.query("11")
        assertNotNull(row)
        assertEquals(service.flattenToString(), row!!.componentName)
        assertEquals("1", row.id)
        assertEquals(1, store.count.value)
    }

    @Test
    fun deleteEmptiesTheTable() {
        val store = PreferredSimStore(app)
        store.update("11", sim1)
        store.update("21", sim2)
        assertEquals(2, store.delete())
        assertNull(store.query("11"))
        assertEquals(0, store.count.value)
        assertEquals(0, PreferredSimStore(app).also { it.load() }.count.value)
    }

    @Test
    fun theTableSurvivesAReload() {
        PreferredSimStore(app).update("11", sim2)
        val again = PreferredSimStore(app)
        again.load()
        assertEquals(1, again.count.value)
        assertEquals("2", again.query("11")!!.id)
        present(sim2)
        assertEquals(sim2, worker(again).doInBackground("0612345678", candidates).selectedPhoneAccountHandle)
    }
}
