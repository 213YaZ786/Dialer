package com.yaz.dialer

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallActionReceiver
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallNotifier
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.CallLogNotificationsActivity
import com.yaz.dialer.core.call.MissedCallNotifier
import com.yaz.dialer.core.call.MissedCallNotifierTest
import com.yaz.dialer.core.update.UpdatedReceiver
import com.yaz.dialer.core.update.Updates
import com.yaz.dialer.feature.call.CallActivity
import com.yaz.dialer.feature.call.openCallScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 5: under `intentMatchingFlags="enforceIntentFilter"` every explicit intent of ours still reaches
 * its component. The intents are the app's own, taken where the app builds them (the call and missed call
 * notifications' PendingIntents, the update notice, the island's way back to the call screen); the two built inside
 * private code (DialerInCallService.openScreen, CallActivity's Add call) are written here as the app writes them.
 * Each is held to the rule Android applies to another app's explicit intent, the strictest case (Android skips the
 * app's own intents and PendingIntents, and the system's), ported from AOSP's
 * https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/pm/SaferIntentUtils.java#enforceIntentFilterMatchingWithIntentMatchingFlags
 * with its filter test
 * https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/services/core/java/com/android/server/IntentResolver.java#intentMatchesFilter
 * The component's filters are the merged manifest's, as Robolectric's package manager parsed them
 * (ShadowPackageManager.getIntentFiltersForActivity, ForReceiver, ForService).
 * not ported: blockNullAction and enforceIntentFilterMatchingWithAppCompat (Android 15's paths, before the flags),
 * reportEvent and the debug log printer (statistics and logs), the system or root caller and the same-app skips (the
 * test takes the caller as another app on purpose).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class IntentMatchingTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private enum class Kind { ACTIVITY, RECEIVER, SERVICE }

    private fun filtersOf(component: ComponentName, kind: Kind): List<IntentFilter> {
        val packages = shadowOf(context.packageManager)
        return when (kind) {
            Kind.ACTIVITY -> packages.getIntentFiltersForActivity(component)
            Kind.RECEIVER -> packages.getIntentFiltersForReceiver(component)
            Kind.SERVICE -> packages.getIntentFiltersForService(component)
        }
    }

    // IntentResolver.intentMatchesFilter: the filter's match of the intent's action, type, scheme, data and categories.
    private fun intentMatchesFilter(filter: IntentFilter, intent: Intent, resolvedType: String?): Boolean {
        val match = filter.match(intent.action, resolvedType, intent.scheme, intent.data, intent.categories, TAG)
        return match >= 0
    }

    // SaferIntentUtils.enforceIntentFilterMatchingWithIntentMatchingFlags, for one resolved component whose
    // application sets enforceIntentFilter (and not allowNullAction): a component without filters is not checked; an
    // intent with no action, or matching none of the filters, is blocked.
    private fun reaches(intent: Intent, kind: Kind): Boolean {
        val comp = filtersOf(intent.component!!, kind)
        if (comp.isEmpty()) return true
        val enforceIntentFilter = true
        val allowNullAction = false
        val resolvedType = intent.resolveTypeIfNeeded(context.contentResolver)
        val hasNullAction = intent.action == null
        var intentMatchesComponent = false
        for (intentFilter in comp) {
            if (intentMatchesFilter(intentFilter, intent, resolvedType)) {
                intentMatchesComponent = true
                break
            }
        }
        var blockIntent = false
        if (enforceIntentFilter) {
            if ((hasNullAction && !allowNullAction) || !intentMatchesComponent) {
                blockIntent = true
            }
        }
        return !blockIntent
    }

    private fun saved(pending: PendingIntent?): Intent {
        assertNotNull(pending)
        return shadowOf(pending).savedIntent
    }

    private fun assertReaches(intent: Intent, target: Class<*>, kind: Kind) {
        assertEquals(target.name, intent.component?.className)
        assertTrue("${intent.action} to ${target.simpleName}", reaches(intent, kind))
    }

    private fun call(phase: CallPhase) = CallInfo(
        id = 7, phase = phase, name = "Ada", number = "+33612345678", connectedAt = 0L,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList()
    )

    @Test
    fun `the ringing call's notification opens the call screen and declines through the receiver`() {
        val note = CallNotifier(context).build(CallsState(listOf(call(CallPhase.RINGING))), screenShown = false)!!
        assertReaches(saved(note.contentIntent), CallActivity::class.java, Kind.ACTIVITY)
        assertReaches(saved(note.fullScreenIntent), CallActivity::class.java, Kind.ACTIVITY)
        val answer = saved(note.extras.getParcelable(Notification.EXTRA_ANSWER_INTENT, PendingIntent::class.java))
        assertReaches(answer, CallActivity::class.java, Kind.ACTIVITY)
        assertEquals(7, answer.getIntExtra(CallActivity.EXTRA_ANSWER, -1))
        val decline = saved(note.extras.getParcelable(Notification.EXTRA_DECLINE_INTENT, PendingIntent::class.java))
        assertEquals(CallNotifier.ACTION_DECLINE, decline.action)
        assertReaches(decline, CallActionReceiver::class.java, Kind.RECEIVER)
    }

    @Test
    fun `the ongoing call's notification brings the call screen back and hangs up through the receiver`() {
        val note = CallNotifier(context).build(CallsState(listOf(call(CallPhase.ACTIVE))), screenShown = true)!!
        assertReaches(saved(note.contentIntent), CallActivity::class.java, Kind.ACTIVITY)
        val hangUp = saved(note.extras.getParcelable(Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java))
        assertEquals(CallNotifier.ACTION_HANG_UP, hangUp.action)
        assertReaches(hangUp, CallActionReceiver::class.java, Kind.RECEIVER)
    }

    @Test
    fun `the missed call's notification opens Recents by its filter, calls back and clears through the receiver`() {
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.POST_NOTIFICATIONS)
        val log = Robolectric.buildContentProvider(MissedCallNotifierTest.TestCallLog::class.java).create(CallLog.AUTHORITY).get()
        log.missed("+33612345678", date = 1_000L)
        MissedCallNotifier.getInstance(context).updateMissedCallNotification(1, "+33612345678")
        val manager = context.getSystemService(NotificationManager::class.java)
        val note = shadowOf(manager).allNotifications.single {
            it.category == Notification.CATEGORY_MISSED_CALL && (it.flags and Notification.FLAG_GROUP_SUMMARY) == 0
        }
        val recents = saved(note.contentIntent)
        assertEquals(Intent.ACTION_VIEW, recents.action)
        assertEquals(CallLog.Calls.CONTENT_TYPE, recents.type)
        assertTrue(filtersOf(recents.component!!, Kind.ACTIVITY).isNotEmpty())
        assertReaches(recents, MainActivity::class.java, Kind.ACTIVITY)
        val clear = saved(note.deleteIntent)
        assertEquals(CallActionReceiver.ACTION_CANCEL_SINGLE_MISSED_CALL, clear.action)
        assertReaches(clear, CallActionReceiver::class.java, Kind.RECEIVER)
        val callBack = saved(note.actions[0].actionIntent)
        assertEquals(CallActionReceiver.ACTION_CALL_BACK_FROM_MISSED_CALL_NOTIFICATION, callBack.action)
        assertReaches(callBack, CallActionReceiver::class.java, Kind.RECEIVER)
        // Message goes through the app's own activity without a filter, which opens the user's messaging app.
        val message = saved(note.actions[1].actionIntent)
        assertReaches(message, CallLogNotificationsActivity::class.java, Kind.ACTIVITY)
        assertEquals(CallLogNotificationsActivity.ACTION_SEND_SMS_FROM_MISSED_CALL_NOTIFICATION, message.action)
    }

    @Test
    fun `the update notice opens MainActivity by its launcher filter`() {
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences(Updates.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Updates.INSTALLING, true).commit()
        UpdatedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        val manager = context.getSystemService(NotificationManager::class.java)
        // The update kit's notice, the one notification this test posts (its id and channel are the kit's own, private).
        val note = shadowOf(manager).allNotifications.single()
        val open = saved(note.contentIntent)
        assertEquals(Intent.ACTION_MAIN, open.action)
        assertReaches(open, MainActivity::class.java, Kind.ACTIVITY)
    }

    // CallIsland.kt's openCallScreen, and DialerInCallService.openScreen, which builds the same intent
    // (Intent(this, CallActivity::class.java) with FLAG_ACTIVITY_NEW_TASK).
    @Test
    fun `the island and the call service open the call screen, which has no filter`() {
        openCallScreen(context)
        val started = shadowOf(context as Application).nextStartedActivity
        assertTrue(filtersOf(started.component!!, Kind.ACTIVITY).isEmpty())
        assertReaches(started, CallActivity::class.java, Kind.ACTIVITY)
        val fromService = Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertReaches(fromService, CallActivity::class.java, Kind.ACTIVITY)
    }

    // CallActivity's Add call, as CallActivity.kt writes it: the dialpad by its DIAL filter (no number).
    @Test
    fun `Add call opens the dialpad by its DIAL filter`() {
        val addCall = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        assertReaches(addCall, MainActivity::class.java, Kind.ACTIVITY)
    }

    // What launchers, other apps and the system send, made explicit to its component: each one matches.
    @Test
    fun `other apps' and the system's intents reach their components by their filters`() {
        val main = ComponentName(context, MainActivity::class.java)
        val tel = Uri.fromParts("tel", "+33612345678", null)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(main)
        assertTrue(reaches(launcher, Kind.ACTIVITY))
        assertTrue(reaches(Intent(Intent.ACTION_DIAL).setComponent(main), Kind.ACTIVITY))
        assertTrue(reaches(Intent(Intent.ACTION_DIAL, tel).setComponent(main), Kind.ACTIVITY))
        assertTrue(reaches(Intent(Intent.ACTION_VIEW, tel).addCategory(Intent.CATEGORY_BROWSABLE).setComponent(main), Kind.ACTIVITY))
        assertTrue(reaches(Intent("com.dialer.app.action.SHOW_NUMBER", tel).setComponent(main), Kind.ACTIVITY))
        assertTrue(reaches(Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE).setComponent(main), Kind.ACTIVITY))
        val inCall = Intent("android.telecom.InCallService").setClassName(context, "com.yaz.dialer.core.call.DialerInCallService")
        assertTrue(reaches(inCall, Kind.SERVICE))
        val screening = Intent("android.telecom.CallScreeningService").setClassName(context, "com.yaz.dialer.core.call.Screening")
        assertTrue(reaches(screening, Kind.SERVICE))
        val missed = Intent(TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION).setClassName(context, "com.yaz.dialer.core.call.MissedCallReceiver")
        assertTrue(reaches(missed, Kind.RECEIVER))
        val replaced = Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setComponent(ComponentName(context, UpdatedReceiver::class.java))
        assertTrue(reaches(replaced, Kind.RECEIVER))
    }

    // The port bites: an explicit intent with no action, or an action or data its filters do not declare, is refused.
    @Test
    fun `an explicit intent outside MainActivity's filters is refused`() {
        val main = ComponentName(context, MainActivity::class.java)
        assertFalse(reaches(Intent().setComponent(main), Kind.ACTIVITY))
        assertFalse(reaches(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", "112", null)).setComponent(main), Kind.ACTIVITY))
        assertFalse(reaches(Intent("com.dialer.app.action.SHOW_NUMBER", Uri.fromParts("smsto", "112", null)).setComponent(main), Kind.ACTIVITY))
        assertFalse(reaches(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org")).setComponent(main), Kind.ACTIVITY))
    }

    // The debug receivers have no filter: adb's `am broadcast -n <component> --es net 2G` (no action) still reaches them.
    @Test
    fun `the debug receivers have no filter, so a broadcast to their component still reaches them`() {
        for (name in listOf("com.yaz.dialer.DebugNetworkReceiver", "com.yaz.dialer.DebugLookReceiver")) {
            val component = ComponentName(context.packageName, name)
            assertTrue(filtersOf(component, Kind.RECEIVER).isEmpty())
            assertTrue(reaches(Intent().setComponent(component).putExtra("net", "2G"), Kind.RECEIVER))
        }
    }

    private companion object {
        const val TAG = "IntentResolver"
    }
}
