package com.yaz.dialer.core.call

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.UserManager
import android.provider.CallLog
import android.provider.CallLog.Calls
import android.service.notification.StatusBarNotification
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.R
import com.yaz.dialer.core.dial.Numbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 44, the missed call notices as LineageOS Dialer posts them (Apache-2.0):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/MissedCallNotifier.java#updateMissedCallNotification
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogNotificationsService.java#onHandleIntent
 * Android's call log stands in a provider of the test on its authority, an SQLite table of the columns the notifier
 * reads, as ClearCallLogWorkerTest's TestCallLog (Robolectric.buildContentProvider(...).create(authority)); the notices
 * are read from Robolectric's ShadowNotificationManager (getActiveNotifications, cancel by tag and id), the actions'
 * intents from ShadowPendingIntent as IntentMatchingTest reads them.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class MissedCallNotifierTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager: NotificationManager get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var log: TestCallLog

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        log = Robolectric.buildContentProvider(TestCallLog::class.java).create(CallLog.AUTHORITY).get()
    }

    private fun update(count: Int, number: String? = null) =
        MissedCallNotifier.getInstance(context).updateMissedCallNotification(count, number)

    private fun active(): List<StatusBarNotification> = manager.activeNotifications.toList()
    private fun summary(): StatusBarNotification? = active().singleOrNull { it.tag == MissedCallConstants.GROUP_SUMMARY_NOTIFICATION_TAG }
    private fun perCall(): List<StatusBarNotification> = active().filter { it.tag?.startsWith(MissedCallConstants.NOTIFICATION_TAG_PREFIX) == true }
    private fun noticeOf(id: Long) = active().singleOrNull { it.tag == MissedCallNotificationTags.getNotificationTagForCallUri(callUri(id)) }
    private fun callUri(id: Long): Uri = ContentUris.withAppendedId(Calls.CONTENT_URI_WITH_VOICEMAIL, id)
    private fun saved(pending: PendingIntent?): Intent = shadowOf(pending!!).savedIntent
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    // BidiFormatter's marks around a number (LRM, RLM, embeddings, isolates) taken out to compare the words.
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        ?.filter { it.code !in 0x200E..0x200F && it.code !in 0x202A..0x202E && it.code !in 0x2066..0x2069 }

    // The receiver's work runs on DialerExecutor, off the test's thread: wait for it, as long as a second at most.
    private fun eventually(condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            Thread.sleep(10)
        }
        assertTrue("condition never met", condition())
    }

    @Test
    fun `one notice per caller under the summary, each at its call's time`() {
        val a = log.missed("+33612345678", date = 1_000L)
        val b = log.missed("+33698765432", date = 2_000L)
        val c = log.missed("+14155550100", date = 3_000L)
        log.missed("+33600000000", date = 500L, new = 0, read = 1)

        update(3)

        val summary = summary()!!.notification
        assertTrue((summary.flags and Notification.FLAG_GROUP_SUMMARY) != 0)
        assertEquals(MissedCallConstants.GROUP_KEY, summary.group)
        assertEquals(context.getString(R.string.notification_missedCallsTitle), summary.title())
        assertEquals("3 missed calls", summary.text())
        assertEquals(Notification.CATEGORY_MISSED_CALL, summary.category)
        assertEquals("phone_missed_call", summary.channelId)
        assertEquals("Missed calls", summary.publicVersion.title())
        assertNull(summary.publicVersion.text())

        assertEquals(3, perCall().size)
        for ((id, number, date) in listOf(Triple(a, "+33612345678", 1_000L), Triple(b, "+33698765432", 2_000L), Triple(c, "+14155550100", 3_000L))) {
            val note = noticeOf(id)!!.notification
            assertEquals("Missed call", note.title())
            assertEquals(Numbers.format(context, number), note.text())
            assertEquals(date, note.`when`)
            assertEquals(MissedCallConstants.GROUP_KEY, note.group)
            assertEquals("Missed call", note.publicVersion.title())
            assertNull(note.publicVersion.text())
            assertEquals(listOf("Call back", "Message"), note.actions.map { it.title.toString() })
            println("TABLE three callers | ${note.title()} | ${note.text()} | ${note.`when`} | ${note.actions.joinToString { it.title }}")
        }
        println("TABLE three callers summary | ${summary.title()} | ${summary.text()} | posted | none")
    }

    @Test
    fun `one caller says Missed call with the caller on the summary`() {
        val id = log.missed("+33612345678", date = 1_000L)

        update(1, "+33612345678")

        val summary = summary()!!.notification
        assertEquals("Missed call", summary.title())
        assertEquals(Numbers.format(context, "+33612345678"), summary.text())
        val note = noticeOf(id)!!.notification
        assertEquals(1_000L, note.`when`)
        assertEquals(listOf("Call back", "Message"), note.actions.map { it.title.toString() })
        println("TABLE one caller | ${note.title()} | ${note.text()} | ${note.`when`} | ${note.actions.joinToString { it.title }}")
        println("TABLE one caller summary | ${summary.title()} | ${summary.text()} | posted | none")
    }

    @Test
    fun `a private number has no actions`() {
        val id = log.missed("", date = 1_000L, presentation = Calls.PRESENTATION_RESTRICTED)

        update(1)

        val note = noticeOf(id)!!.notification
        assertEquals("Missed call", note.title())
        assertEquals("Private number", note.text())
        assertTrue(note.actions.isNullOrEmpty())
        println("TABLE private number | ${note.title()} | ${note.text()} | ${note.`when`} | none")
    }

    @Test
    fun `locked before the first unlock, the notices have no actions and no name`() {
        shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(false)
        val id = log.missed("+33612345678", date = 1_000L)

        update(1, "+33612345678")

        val note = noticeOf(id)!!.notification
        assertEquals(Numbers.format(context, "+33612345678"), note.text())
        assertTrue(note.actions.isNullOrEmpty())
        println("TABLE locked | ${note.title()} | ${note.text()} | ${note.`when`} | none")
    }

    @Test
    fun `a restricted handle has no actions`() {
        val id = log.missed("RESTRICTED", date = 1_000L)

        update(1)

        assertTrue(noticeOf(id)!!.notification.actions.isNullOrEmpty())
    }

    @Test
    fun `a SIP address gets Call back but no Message`() {
        val id = log.missed("ada@sip.example.org", date = 1_000L)

        update(1)

        assertEquals(listOf("Call back"), noticeOf(id)!!.notification.actions.map { it.title.toString() })
    }

    @Test
    fun `Call back marks that call read and cancels its notice`() {
        val a = log.missed("+33612345678", date = 1_000L)
        val b = log.missed("+33698765432", date = 2_000L)
        update(2)

        val callBack = saved(noticeOf(a)!!.notification.actions[0].actionIntent)
        assertEquals(CallActionReceiver.ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION, callBack.action)
        assertEquals(CallActionReceiver::class.java.name, callBack.component?.className)
        CallActionReceiver().onReceive(context, callBack)

        eventually { noticeOf(a) == null }
        assertEquals(0 to 1, log.flags(a))
        assertEquals(1 to 0, log.flags(b))
        assertTrue(noticeOf(b) != null)
        assertTrue(summary() != null)
    }

    @Test
    fun `Message opens the messaging app, marks that call read and cancels its notice`() {
        val a = log.missed("+33612345678", date = 1_000L)
        update(1)

        val message = saved(noticeOf(a)!!.notification.actions[1].actionIntent)
        assertEquals(CallLogNotificationsActivity::class.java.name, message.component?.className)
        val activity = Robolectric.buildActivity(CallLogNotificationsActivity::class.java, message).create().get()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, started.action)
        assertEquals(Uri.fromParts("smsto", "+33612345678", null), started.data)
        assertTrue(activity.isFinishing)
        eventually { noticeOf(a) == null }
        assertEquals(0 to 1, log.flags(a))
        // The summary goes with the last notice.
        assertNull(summary())
    }

    @Test
    fun `a swipe marks that call read, the summary going with the last`() {
        val a = log.missed("+33612345678", date = 1_000L)
        val b = log.missed("+33698765432", date = 2_000L)
        update(2)

        CallActionReceiver().onReceive(context, saved(noticeOf(a)!!.notification.deleteIntent))
        eventually { noticeOf(a) == null }
        assertEquals(0 to 1, log.flags(a))
        assertTrue(summary() != null)

        CallActionReceiver().onReceive(context, saved(noticeOf(b)!!.notification.deleteIntent))
        eventually { noticeOf(b) == null }
        assertEquals(0 to 1, log.flags(b))
        assertNull(summary())
        assertTrue(perCall().isEmpty())
    }

    @Test
    fun `the summary's swipe clears all and marks all read`() {
        val a = log.missed("+33612345678", date = 1_000L)
        val b = log.missed("+33698765432", date = 2_000L)
        update(2)

        CallActionReceiver().onReceive(context, saved(summary()!!.notification.deleteIntent))

        eventually { active().isEmpty() }
        assertEquals(0 to 1, log.flags(a))
        assertEquals(0 to 1, log.flags(b))
    }

    @Test
    fun `count 0 cancels all and marks all read`() {
        val a = log.missed("+33612345678", date = 1_000L)
        val b = log.missed("+33698765432", date = 2_000L)
        update(2)
        assertEquals(3, active().size)

        update(0)

        assertTrue(active().isEmpty())
        assertEquals(0 to 1, log.flags(a))
        assertEquals(0 to 1, log.flags(b))
    }

    @Test
    fun `an encrypted missed call adds to the group, another app's self-managed call does not`() {
        // SMS installed, signed as this app; its line and another app's, both self-managed, registered in Telecom.
        val signature = arrayOf(Signature("0123abcd"))
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).signatures = signature
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = "com.yaz.sms"; signatures = signature })
        val smsLine = PhoneAccountHandle(ComponentName("com.yaz.sms", "com.yaz.sms.call.Line"), "chat")
        val otherLine = PhoneAccountHandle(ComponentName("org.example.voip", "org.example.voip.Line"), "voip")
        val telecom = context.getSystemService(TelecomManager::class.java)
        for (handle in listOf(smsLine, otherLine)) {
            telecom.registerPhoneAccount(PhoneAccount.builder(handle, "line").setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED).build())
        }

        val plain = log.missed("+33612345678", date = 1_000L)
        update(1)
        val encrypted = log.missed("+33698765432", date = 2_000L, account = smsLine)
        val other = log.missed("+33611111111", date = 3_000L, account = otherLine)
        update(CallActionReceiver.UNKNOWN_MISSED_CALL_COUNT, "+33698765432")

        assertTrue(noticeOf(plain) != null)
        assertTrue(noticeOf(encrypted) != null)
        assertNull(noticeOf(other))
        assertEquals("2 missed calls", summary()!!.notification.text())
    }

    /**
     * Android's call log: the columns the notifier reads and writes, in an SQLite table in memory. An update on one
     * call's URI touches that row alone, as CallLogProvider does.
     */
    class TestCallLog : ContentProvider() {
        private lateinit var db: SQLiteDatabase

        override fun onCreate(): Boolean {
            db = SQLiteDatabase.create(null)
            db.execSQL(
                "CREATE TABLE calls (${Calls._ID} INTEGER PRIMARY KEY, ${Calls.NUMBER} TEXT, ${Calls.VOICEMAIL_URI} TEXT, " +
                    "${Calls.NUMBER_PRESENTATION} INTEGER, ${Calls.PHONE_ACCOUNT_COMPONENT_NAME} TEXT, ${Calls.PHONE_ACCOUNT_ID} TEXT, " +
                    "${Calls.COUNTRY_ISO} TEXT, ${Calls.DATE} INTEGER, ${Calls.TYPE} INTEGER, ${Calls.NEW} INTEGER, ${Calls.IS_READ} INTEGER)"
            )
            return true
        }

        fun missed(
            number: String,
            date: Long,
            new: Int = 1,
            read: Int = 0,
            presentation: Int = Calls.PRESENTATION_ALLOWED,
            account: PhoneAccountHandle? = null,
        ): Long = db.insert("calls", null, ContentValues().apply {
            put(Calls.NUMBER, number)
            put(Calls.DATE, date)
            put(Calls.TYPE, Calls.MISSED_TYPE)
            put(Calls.NEW, new)
            put(Calls.IS_READ, read)
            put(Calls.NUMBER_PRESENTATION, presentation)
            put(Calls.COUNTRY_ISO, "FR")
            account?.let {
                put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, it.componentName.flattenToString())
                put(Calls.PHONE_ACCOUNT_ID, it.id)
            }
        })

        /** NEW and IS_READ of a call. */
        fun flags(id: Long): Pair<Int, Int> =
            db.query("calls", arrayOf(Calls.NEW, Calls.IS_READ), "${Calls._ID} = ?", arrayOf(id.toString()), null, null, null).use {
                it.moveToFirst()
                it.getInt(0) to it.getInt(1)
            }

        private fun rowSelection(uri: Uri, selection: String?): String? {
            val id = uri.lastPathSegment?.toLongOrNull() ?: return selection
            return if (selection == null) "${Calls._ID} = $id" else "${Calls._ID} = $id AND ($selection)"
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            db.query("calls", projection, rowSelection(uri, selection), selectionArgs, null, null, sortOrder)

        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
            db.update("calls", values, rowSelection(uri, selection), selectionArgs)

        override fun insert(uri: Uri, values: ContentValues?): Uri? = ContentUris.withAppendedId(Calls.CONTENT_URI, db.insert("calls", null, values))
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = db.delete("calls", rowSelection(uri, selection), selectionArgs)
        override fun getType(uri: Uri): String? = null
    }
}
