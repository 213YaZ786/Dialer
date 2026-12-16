package com.yaz.dialer

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import android.telecom.PhoneAccountHandle
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallActionReceiver
import com.yaz.dialer.core.call.LegacyVoicemailNotificationReceiver
import com.yaz.dialer.core.dial.Numbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 73, the voicemail notice as LineageOS Dialer posts it (Apache-2.0):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/voicemail/LegacyVoicemailNotificationReceiver.java#onReceive
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/LegacyVoicemailNotifier.java#createNotification
 * The broadcast telephony sends (TelephonyManager's extras) handed to the receiver's onReceive, the notice read from
 * Robolectric's ShadowNotificationManager, its intents from ShadowPendingIntent, as MissedCallNotifierTest reads them;
 * the pinned TelephonyManager given through ShadowTelephonyManager.setTelephonyManagerForHandle.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class LegacyVoicemailNotificationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager: NotificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val handle = PhoneAccountHandle(ComponentName("com.android.phone", "TelephonyConnectionService"), "8933")
    private val number = "+33612345678"

    private lateinit var call: PendingIntent
    private lateinit var settings: PendingIntent

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val telephony = context.getSystemService(TelephonyManager::class.java)
        shadowOf(telephony).setTelephonyManagerForHandle(handle, telephony)
        call = PendingIntent.getActivity(
            context, 1, Intent(Intent.ACTION_CALL).setPackage("com.android.phone"), PendingIntent.FLAG_IMMUTABLE
        )
        settings = PendingIntent.getActivity(
            context, 2, Intent(TelephonyManager.ACTION_CONFIGURE_VOICEMAIL), PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun receive(count: Int? = null, isRefresh: Boolean = false, voicemailNumber: String? = number) {
        val intent = Intent(TelephonyManager.ACTION_SHOW_VOICEMAIL_NOTIFICATION)
            .putExtra(TelephonyManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
            .putExtra(LegacyVoicemailNotificationReceiver.EXTRA_IS_REFRESH, isRefresh)
            .putExtra(TelephonyManager.EXTRA_LAUNCH_VOICEMAIL_SETTINGS_INTENT, settings)
        if (count != null) intent.putExtra(TelephonyManager.EXTRA_NOTIFICATION_COUNT, count)
        if (voicemailNumber != null) {
            intent.putExtra(TelephonyManager.EXTRA_VOICEMAIL_NUMBER, voicemailNumber)
            intent.putExtra(TelephonyManager.EXTRA_CALL_VOICEMAIL_INTENT, call)
        }
        LegacyVoicemailNotificationReceiver().onReceive(context, intent)
    }

    private fun notices(): List<StatusBarNotification> = manager.activeNotifications.filter { it.tag == "LegacyVoicemail" }
    private fun notice(): Notification? = notices().singleOrNull()?.notification
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    /** The user swipes the notice away: its delete intent reaches CallActionReceiver. */
    private fun dismiss() {
        val deleteIntent = shadowOf(notice()!!.deleteIntent).savedIntent
        assertEquals(ComponentName(context, CallActionReceiver::class.java), deleteIntent.component)
        CallActionReceiver().onReceive(context, deleteIntent)
        manager.cancelAll()
    }

    @Test
    fun `count 2 posts one notice titled for 2`() {
        receive(count = 2)

        assertEquals(1, notices().size)
        val note = notice()!!
        assertEquals("2 Voicemails", note.title())
        assertEquals("Dial " + Numbers.format(context, number), note.text())
        assertEquals(call, note.contentIntent)
        assertEquals("phone_voicemail", note.channelId)
        assertNotNull(manager.getNotificationChannel("phone_voicemail"))
        assertTrue(shadowOf(note.deleteIntent).isBroadcast)
        assertTrue(shadowOf(note.deleteIntent).isImmutable)
    }

    @Test
    fun `count absent posts Voicemail`() {
        receive(count = null)

        assertEquals("Voicemail", notice()!!.title())
    }

    @Test
    fun `count 0 cancels`() {
        receive(count = 3)
        assertNotNull(notice())

        receive(count = 0)

        assertTrue(notices().isEmpty())
    }

    @Test
    fun `a refresh after a dismissal posts nothing`() {
        receive(count = 1)
        dismiss()

        receive(count = 1, isRefresh = true)

        assertNull(notice())
    }

    @Test
    fun `a new voicemail after a dismissal posts again`() {
        receive(count = 1)
        dismiss()

        receive(count = 2, isRefresh = false)

        assertEquals("2 Voicemails", notice()!!.title())
        receive(count = 2, isRefresh = true)
        assertEquals("2 Voicemails", notice()!!.title())
    }

    @Test
    fun `no number shows the unknown text and opens the settings`() {
        receive(count = 1, voicemailNumber = null)

        val note = notice()!!
        assertEquals("Voicemail number unknown", note.text())
        assertEquals(settings, note.contentIntent)
    }
}
