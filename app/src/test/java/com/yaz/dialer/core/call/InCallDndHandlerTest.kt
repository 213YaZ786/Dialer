package com.yaz.dialer.core.call

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers

/**
 * Requests.md point 24, Do Not Disturb during calls: LineageOS InCallUI's InCallDndHandler as CallStore runs it. The
 * user's filter is saved when the calls start (InCallPresenter's setUp), Android's filter set while a call is active
 * and the saved one given back once it ends; nothing changes with the switch off or without Android's notification
 * policy access.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallDndHandler.java#InCallDndHandler
 * The interruption filter and the policy access are Robolectric's ShadowNotificationManager's; the calls are made and
 * moved as InCallVibrationHandlerTest's.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class InCallDndHandlerTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val notificationManager: NotificationManager get() = context.getSystemService(NotificationManager::class.java)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @After
    fun shortcutWorkEnds() = awaitShortcutWork()

    private var ids = 0

    private fun details(state: Int, cause: Int? = null): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(state)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        if (cause != null) ReflectionHelpers.setField(details, "mDisconnectCause", DisconnectCause(cause))
        return details
    }

    private fun added(store: CallStore, details: Call.Details): Call {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call${ids++}", null, context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        store.add(call)
        idle()
        return call
    }

    private fun moved(call: Call, details: Call.Details) {
        Shadow.extract<ShadowCall>(call).setDetails(details)
        Shadow.extract<ShadowCall>(call).triggerStateChanged(details.state)
        idle()
    }

    /**
     * The user's own filter before the calls, the switch, the access; then a call placed, answered, ended and gone:
     * the filter during the call and after it.
     */
    private fun callWith(enableDndInCall: Boolean, granted: Boolean): Pair<Int, Int> {
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(granted)
        val settings = SettingsStore(context)
        settings.update { it.copy(enableDndInCall = enableDndInCall) }
        val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), settings)

        val call = added(store, details(Call.STATE_DIALING))
        moved(call, details(Call.STATE_ACTIVE))
        val during = notificationManager.currentInterruptionFilter
        moved(call, details(Call.STATE_DISCONNECTED, DisconnectCause.REMOTE))
        store.remove(call)
        idle()
        return during to notificationManager.currentInterruptionFilter
    }

    @Test
    fun onWithAccessSilencesTheCallThenGivesTheFilterBack() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_NONE to NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            callWith(enableDndInCall = true, granted = true)
        )
    }

    @Test
    fun offLeavesTheFilter() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY to NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            callWith(enableDndInCall = false, granted = true)
        )
    }

    @Test
    fun withoutAccessLeavesTheFilter() {
        assertEquals(
            NotificationManager.INTERRUPTION_FILTER_PRIORITY to NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            callWith(enableDndInCall = true, granted = false)
        )
    }

    // A filter changed by the user between two calls is the one the next call gives back: it is saved at each set up.
    @Test
    fun eachCallSavesTheFilterOfItsStart() {
        callWith(enableDndInCall = true, granted = true)
        shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
        notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        val settings = SettingsStore(context)
        val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), settings)
        val call = added(store, details(Call.STATE_DIALING))
        moved(call, details(Call.STATE_ACTIVE))
        assertEquals(NotificationManager.INTERRUPTION_FILTER_NONE, notificationManager.currentInterruptionFilter)
        moved(call, details(Call.STATE_DISCONNECTED, DisconnectCause.LOCAL))
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, notificationManager.currentInterruptionFilter)
    }
}
