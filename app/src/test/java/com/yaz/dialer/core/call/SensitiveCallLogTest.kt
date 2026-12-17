package com.yaz.dialer.core.call

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.provider.CallLog
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.R
import com.yaz.dialer.core.helplines.SensitiveCallLog
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * Requests.md point 76, a helpline's number leaves no trace: the log's rows Telecom's CallLogManager#okayToLogCall
 * refuses are deleted, an ordinary row stays; CallStore shows the call as CallerInfoUtils#modifyPossibleSensitiveNumber
 * does, "Unknown" with PRESENTATION_UNKNOWN, an ordinary call untouched.
 * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallLogManager.java#okayToLogCall
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/CallerInfoUtils.java#modifyPossibleSensitiveNumber
 * The SIM of France (MCC 208) shadowed as SensitivePhoneNumbersTest shadows it; the log is MissedCallNotifierTest's
 * TestCallLog; the Telecom call made as CallSubjectTest makes it.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/SensitivePhoneNumbersTest.kt#listOfTheSimsCountrySortedByName
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/MissedCallNotifierTest.kt#TestCallLog
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/CallSubjectTest.kt#ringing
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class SensitiveCallLogTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before
    fun setUp() {
        shadowOf(context as Application).grantPermissions(
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
        )
        val subs = context.getSystemService(SubscriptionManager::class.java)
        val sim = SubscriptionInfoBuilder.newBuilder().setId(1).setMcc("208").setCountryIso("fr").buildSubscriptionInfo()
        shadowOf(subs).setActiveSubscriptionInfos(sim)
    }

    @After
    fun tearDown() = awaitShortcutWork()

    private fun ids(): List<Long> =
        context.contentResolver.query(Calls.CONTENT_URI, arrayOf(Calls._ID), null, null, "${Calls._ID} ASC")!!.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    @Test
    fun helplinesRowsAreDeleted_anOrdinaryRowStays() {
        val log = Robolectric.buildContentProvider(MissedCallNotifierTest.TestCallLog::class.java).create(CallLog.AUTHORITY).get()
        val violence = log.missed("3919", 1_000)
        val children = log.missed("119", 2_000)
        val ordinary = log.missed("+33612345678", 3_000)

        val deleted = SensitiveCallLog.deleteSensitiveCalls(context)

        assertEquals(setOf(violence, children), deleted)
        assertEquals(listOf(ordinary), ids())
    }

    @Test
    fun withoutWriteCallLog_theRowsAreStillFound() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.WRITE_CALL_LOG)
        val log = Robolectric.buildContentProvider(MissedCallNotifierTest.TestCallLog::class.java).create(CallLog.AUTHORITY).get()
        val violence = log.missed("3919", 1_000)
        val ordinary = log.missed("+33612345678", 2_000)

        assertEquals(setOf(violence), SensitiveCallLog.deleteSensitiveCalls(context))
        assertEquals(listOf(violence, ordinary), ids())
    }

    @Test
    fun aHelplinesMissedCallIsNeverAmongTheNewCalls() {
        val log = Robolectric.buildContentProvider(MissedCallNotifierTest.TestCallLog::class.java).create(CallLog.AUTHORITY).get()
        log.missed("3919", 1_000)
        log.missed("+33612345678", 2_000)

        val newCalls = CallLogNotificationsQueryHelper.getInstance(context).getNewMissedCalls()!!

        assertEquals(listOf("+33612345678"), newCalls.map { it.number })
    }

    @Test
    fun aCallTo3919_readsUnknown() {
        val call = ringing("3919")
        assertEquals(context.getString(R.string.unknown), call.number)
        assertEquals(TelecomManager.PRESENTATION_UNKNOWN, call.numberPresentation)
        assertEquals(null, call.name)
    }

    @Test
    fun anOrdinaryCall_isUntouched() {
        val call = ringing("+33612345678")
        assertFalse(call.number == context.getString(R.string.unknown))
        assertTrue(call.number.filter(Char::isDigit).endsWith("612345678"))
        assertEquals(TelecomManager.PRESENTATION_ALLOWED, call.numberPresentation)
    }

    /** android.telecom.InCallAdapter over a stand-in for Telecom's IInCallAdapter binder, answering nothing. */
    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> return@newProxyInstance System.identityHashCode(proxy)
                "equals" -> return@newProxyInstance proxy === args?.get(0)
                "toString" -> return@newProxyInstance "IInCallAdapter"
            }
            null
        }
        val constructor = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder)
        constructor.isAccessible = true
        return constructor.newInstance(telecom)
    }

    /** A ringing Telecom call from [number]: its hidden constructor (Phone, id, InCallAdapter, package, target SDK), then its details. */
    private fun ringing(number: String): CallInfo {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_INCOMING)
            .setState(Call.STATE_RINGING)
            .setHandle(Uri.fromParts("tel", number, null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        Shadow.extract<ShadowCall>(call).setDetails(details)
        val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SettingsStore(context))
        store.add(call)
        idle()
        return store.state.value.calls.single()
    }
}
