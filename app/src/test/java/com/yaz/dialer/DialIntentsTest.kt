package com.yaz.dialer

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.dial.DialRequests
import com.yaz.dialer.feature.dialpad.configureScreenFromIntent
import com.yaz.dialer.feature.dialpad.fillDigitsIfNecessary
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 25: the intents the model's MainActivity answers, each taken by one of our MainActivity's filters
 * (the merged manifest's, as Robolectric's package manager parsed them, matched as IntentMatchingTest matches them:
 * IntentFilter.match, AOSP's IntentResolver#intentMatchesFilter), then handled as the model's
 * OldMainActivityPeer#isDialOrAddCallIntent and DialpadFragment#fillDigitsIfNecessary handle them:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/OldMainActivityPeer.java#isDialOrAddCallIntent
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#fillDigitsIfNecessary
 * A contact's data URI is answered by a stand-in of Android's old contacts provider under its authority, registered as
 * Robolectric's guide registers a provider (Robolectric.setupContentProvider), as SettingsBothWaysTest's StandInContacts.
 * An intent from outside only ever fills the dialpad: no call is placed by any of them (DialRequests.open).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DialIntentsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun forgetQueries() {
        StandInOldContacts.queries = 0
        StandInOldContacts.refuse = false
    }

    // The merged manifest's filters of MainActivity, IntentMatchingTest's filtersOf and intentMatchesFilter.
    // https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/IntentResolver.java#intentMatchesFilter
    private fun takenByMainActivity(intent: Intent): Boolean {
        val filters = shadowOf(context.packageManager)
            .getIntentFiltersForActivity(ComponentName(context, MainActivity::class.java))
        val categories = setOf(Intent.CATEGORY_DEFAULT) + intent.categories.orEmpty()
        return filters.any { it.match(intent.action, intent.type, intent.scheme, intent.data, categories, "DialIntentsTest") >= 0 }
    }

    // The model's MainActivity filters, each one: a contact's phone or person row, voicemail, the headset's call
    // button, and Telephony's dialer and recent calls actions.
    @Test
    fun `every filter of the model takes its intent`() {
        val phoneRow = Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, PHONE_TYPE)
        val personRow = Intent(Intent.ACTION_DIAL).setDataAndType(PERSON_ROW, PERSON_TYPE)
        assertTrue(takenByMainActivity(phoneRow))
        assertTrue(takenByMainActivity(personRow))
        assertTrue(takenByMainActivity(Intent(Intent.ACTION_DIAL, Uri.parse("voicemail:"))))
        assertTrue(takenByMainActivity(Intent(Intent.ACTION_CALL_BUTTON)))
        assertTrue(takenByMainActivity(Intent("com.android.phone.action.TOUCH_DIALER")))
        assertTrue(takenByMainActivity(Intent("com.android.phone.action.RECENT_CALLS")))
        // A DIAL of another type is not ours.
        assertFalse(takenByMainActivity(Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, "image/png")))
    }

    // OldMainActivityPeer#isDialOrAddCallIntent: any DIAL, a VIEW of a tel: number, or the in-call screen's Add call;
    // the call button, TOUCH_DIALER and RECENT_CALLS only bring the app forward.
    @Test
    fun `a dial or add call intent opens the dialpad, the others only the app`() {
        assertTrue(isDialOrAddCallIntent(Intent(Intent.ACTION_DIAL)))
        assertTrue(isDialOrAddCallIntent(Intent(Intent.ACTION_DIAL, Uri.parse("voicemail:"))))
        assertTrue(isDialOrAddCallIntent(Intent(Intent.ACTION_VIEW, Uri.parse("tel:0612345678"))))
        assertTrue(isDialOrAddCallIntent(Intent(Intent.ACTION_VIEW).putExtra("add_call_mode", true)))
        assertFalse(isDialOrAddCallIntent(Intent(Intent.ACTION_VIEW, PHONE_ROW)))
        assertFalse(isDialOrAddCallIntent(Intent(Intent.ACTION_CALL_BUTTON)))
        assertFalse(isDialOrAddCallIntent(Intent("com.android.phone.action.TOUCH_DIALER")))
        assertFalse(isDialOrAddCallIntent(Intent("com.android.phone.action.RECENT_CALLS")))
        assertFalse(isDialOrAddCallIntent(null))
    }

    // fillDigitsIfNecessary's tel: branch: Unicode digits and keypad letters become digits, then DialRequests keeps
    // what can be dialled.
    @Test
    fun `a tel link fills its digits with letters and Unicode digits made digits`() {
        assertEquals("1-800-3569377", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:1-800-FLOWERS"))))
        assertEquals("0612", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:٠٦١٢"))))
        assertEquals("18003569377", DialRequests.fromLink("1-800-3569377"))
    }

    // fillDigitsIfNecessary's query: the row's number, asked with the contacts permission only.
    @Test
    fun `a contact's phone or person row fills the number queried`() {
        StandInOldContacts.register()
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals("+33612345678", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, PHONE_TYPE)))
        assertEquals("+33612345678", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL).setDataAndType(PERSON_ROW, PERSON_TYPE)))
        assertEquals(2, StandInOldContacts.queries)
        // Another type is never queried.
        assertEquals("", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, "text/plain")))
        assertEquals(2, StandInOldContacts.queries)
    }

    @Test
    fun `without the contacts permission nothing is queried`() {
        StandInOldContacts.register()
        shadowOf(context as Application).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertNull(fillDigitsIfNecessary(context, Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, PHONE_TYPE)))
        assertEquals(0, StandInOldContacts.queries)
    }

    // A provider that refuses, or no provider at all, fills nothing: another app's URI never breaks the dialpad.
    @Test
    fun `a refusing or missing provider fills nothing`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals("", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, PHONE_TYPE)))
        StandInOldContacts.register()
        StandInOldContacts.refuse = true
        assertEquals("", configureScreenFromIntent(context, Intent(Intent.ACTION_DIAL).setDataAndType(PHONE_ROW, PHONE_TYPE)))
    }

    // The model's voicemail: filter opens the dialpad, which its fill leaves empty (no tel: number, no contact row).
    @Test
    fun `voicemail opens the dialpad empty`() {
        val voicemail = Intent(Intent.ACTION_DIAL, Uri.parse("voicemail:"))
        assertTrue(isDialOrAddCallIntent(voicemail))
        assertEquals("", configureScreenFromIntent(context, voicemail))
    }

    // configureScreenFromIntent: Add call shows the dialpad as it is, whatever number the intent holds.
    @Test
    fun `add call shows the dialpad empty`() {
        val addCall = Intent(Intent.ACTION_DIAL, Uri.parse("tel:0612345678")).putExtra("add_call_mode", true)
        assertEquals("", configureScreenFromIntent(context, addCall))
    }

    /**
     * Android's old contacts provider (authority "contacts") as fillDigitsIfNecessary reads it: the number of the row
     * asked, in the columns asked; refusing when told to, as a provider of another app may.
     */
    class StandInOldContacts : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            queries++
            if (refuse) throw SecurityException("refused")
            val columns = projection ?: arrayOf("number", "number_key")
            return MatrixCursor(columns).apply {
                addRow(columns.map { if (it == "number") "+33612345678" else "87654321633" })
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

        companion object {
            var queries = 0
            var refuse = false

            fun register() {
                Robolectric.setupContentProvider(StandInOldContacts::class.java, "contacts")
            }
        }
    }

    private companion object {
        val PHONE_ROW: Uri = Uri.parse("content://contacts/phones/7")
        val PERSON_ROW: Uri = Uri.parse("content://contacts/people/7")
        const val PHONE_TYPE = "vnd.android.cursor.item/phone"
        const val PERSON_TYPE = "vnd.android.cursor.item/person"
    }
}
