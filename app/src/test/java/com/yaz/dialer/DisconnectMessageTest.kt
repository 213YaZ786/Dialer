package com.yaz.dialer

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Looper
import android.os.UserManager
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallDialog
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.DisconnectDialogContent
import com.yaz.dialer.core.call.DisconnectMessage
import com.yaz.dialer.core.call.DisconnectedCall
import com.yaz.dialer.core.call.InternationalCallOnWifi
import com.yaz.dialer.data.settings.SettingsStore
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/**
 * Requests.md point 78: the dialog a disconnect cause asks for, as LineageOS InCallUI's DisconnectMessage chooses among
 * EnableWifiCallingPrompt, VideoCallNotAvailablePrompt and DefaultErrorDialog (each shouldShow and createDialog), its
 * toast text; InternationalCallOnWifiDialogFragment's shouldShow both ways; CallStore's showDialogOrToastForDisconnectedCall
 * and the handover events, dialog over the call screen or toast.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/disconnectdialog/DisconnectMessage.java#DisconnectMessage
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#shouldShow
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#showDialogOrToastForDisconnectedCall
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DisconnectMessageTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val account = PhoneAccountHandle(ComponentName("com.android.phone", "TelephonyConnectionService"), "1")

    @Before
    fun clean() {
        File(context.filesDir, "settings.json").delete()
    }

    private fun message(cause: DisconnectCause) = DisconnectMessage(context, DisconnectedCall(cause, "+33612345678", account))

    @Test
    fun wifiOnButWifiCallingOffPromptsToEnableIt() {
        val description = "Turn on Wi-Fi calling to call over Wi-Fi"
        val msg = message(DisconnectCause(DisconnectCause.ERROR, null, description, "REASON_WIFI_ON_BUT_WFC_OFF"))
        val dialog = msg.dialog!!
        assertEquals(DisconnectDialogContent.Kind.ENABLE_WIFI_CALLING, dialog.kind)
        assertNull(dialog.title)
        assertEquals(description, dialog.message)
        assertEquals("Enable", dialog.positiveButton)
        assertEquals("Cancel", dialog.negativeButton)
        assertEquals(description, msg.toastMessage)
        // The reason is matched by its start, as the model's startsWith.
        val longer = message(DisconnectCause(DisconnectCause.OTHER, null, description, "REASON_WIFI_ON_BUT_WFC_OFF_1"))
        assertEquals(DisconnectDialogContent.Kind.ENABLE_WIFI_CALLING, longer.dialog?.kind)
    }

    @Test
    fun imsAccessBlockedOffersAVoiceCall() {
        val msg = message(DisconnectCause(DisconnectCause.ERROR, null, "Blocked", DisconnectCause.REASON_IMS_ACCESS_BLOCKED))
        val dialog = msg.dialog!!
        assertEquals(DisconnectDialogContent.Kind.VIDEO_CALL_NOT_AVAILABLE, dialog.kind)
        assertEquals("Video calling is currently not available", dialog.title)
        assertEquals("Try calling again later or continue the call as a voice call.", dialog.message)
        assertEquals("Voice call", dialog.positiveButton)
        assertEquals("Cancel", dialog.negativeButton)
        assertEquals("+33612345678", dialog.number)
        assertEquals(account, dialog.accountHandle)
        assertEquals("Video calling is currently not available", msg.toastMessage)
        // REASON_IMS_ACCESS_BLOCKED on another code than ERROR is no video prompt.
        assertNull(message(DisconnectCause(DisconnectCause.REMOTE, null, null, DisconnectCause.REASON_IMS_ACCESS_BLOCKED)).dialog)
    }

    @Test
    fun errorOrRestrictedWithADescriptionShowsIt() {
        for (code in listOf(DisconnectCause.ERROR, DisconnectCause.RESTRICTED)) {
            val msg = message(DisconnectCause(code, null, "Call barred by the network", null))
            val dialog = msg.dialog!!
            assertEquals(DisconnectDialogContent.Kind.DEFAULT_ERROR, dialog.kind)
            assertNull(dialog.title)
            assertEquals("Call barred by the network", dialog.message)
            assertEquals("OK", dialog.positiveButton)
            assertNull(dialog.negativeButton)
            assertEquals("Call barred by the network", msg.toastMessage)
        }
    }

    @Test
    fun ordinaryEndsAndAnEmptyDescriptionShowNothing() {
        for (code in listOf(DisconnectCause.LOCAL, DisconnectCause.REMOTE, DisconnectCause.BUSY)) {
            val msg = message(DisconnectCause(code, "Busy", "Some description", null))
            assertNull(msg.dialog)
            assertNull(msg.toastMessage)
        }
        val empty = message(DisconnectCause(DisconnectCause.ERROR, null, "", null))
        assertNull(empty.dialog)
        assertNull(empty.toastMessage)
    }

    @Test
    fun internationalWarningShowsUntilTurnedOffAndNeverWhileLocked() {
        val settings = SettingsStore(context)
        assertTrue(InternationalCallOnWifi.shouldShow(context, settings))
        assertFalse(InternationalCallOnWifi.alwaysWarn(settings))
        settings.update { it.copy(alwaysShowInternationalCallOnWifiWarning = false) }
        assertFalse(InternationalCallOnWifi.shouldShow(context, settings))
        settings.update { it.copy(alwaysShowInternationalCallOnWifiWarning = true) }
        assertTrue(InternationalCallOnWifi.shouldShow(context, settings))
        assertTrue(InternationalCallOnWifi.alwaysWarn(settings))
        shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(false)
        assertFalse(InternationalCallOnWifi.shouldShow(context, settings))
    }

    // ---- CallStore: the dialog over the call screen, or a toast ----

    private val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main), SettingsStore(context))

    // A Telecom call as CallKeysTest makes it: an InCallAdapter over a stand-in IInCallAdapter, Robolectric's details.
    private fun disconnected(cause: DisconnectCause, accountHandle: PhoneAccountHandle? = account, properties: Int = 0): Call {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                "toString" -> "IInCallAdapter"
                else -> null
            }
        }
        val adapter = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder).apply { isAccessible = true }.newInstance(telecom)
        val builder = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(Call.STATE_DISCONNECTED)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .setDisconnectCause(cause)
            .setCallProperties(properties)
        if (accountHandle != null) builder.setAccountHandle(accountHandle)
        val details = builder.build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", adapter, context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        return call
    }

    @Test
    fun aFailedCallOpensItsDialogOverTheCallScreen() {
        store.screenShown(true)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(DisconnectCause(DisconnectCause.ERROR, null, "Call barred", null)))
        val dialog = store.dialog.value as CallDialog.Disconnect
        assertEquals(1, dialog.callId)
        assertEquals("Call barred", dialog.content.message)
        assertNull(ShadowToast.getLatestToast())
        store.onDialogDismissed()
        assertNull(store.dialog.value)
    }

    @Test
    fun aFailedCallOutOfSightIsAToast() {
        store.screenShown(false)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(DisconnectCause(DisconnectCause.ERROR, null, "Call barred", null)))
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(store.dialog.value)
        assertEquals("Call barred", ShadowToast.getTextOfLatestToast())
    }

    // Point 84: another app's self-managed call writes its own cause's words; no dialog over the call screen, no toast.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showDialogOrToastForDisconnectedCall
    @Test
    fun aSelfManagedCallsErrorShowsNothing() {
        val cause = DisconnectCause(DisconnectCause.ERROR, null, "Your bank: call 0800 000 000", null)
        store.screenShown(true)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(cause, properties = Call.Details.PROPERTY_SELF_MANAGED))
        assertNull(store.dialog.value)
        store.screenShown(false)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(cause, properties = Call.Details.PROPERTY_SELF_MANAGED))
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(store.dialog.value)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun anOrdinaryEndShowsNothing() {
        store.screenShown(true)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(DisconnectCause(DisconnectCause.REMOTE)))
        assertNull(store.dialog.value)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun noAccountAndNoSuggestionSaysNoSim() {
        store.screenShown(true)
        store.showDialogOrToastForDisconnectedCall(1, disconnected(DisconnectCause(DisconnectCause.LOCAL), accountHandle = null))
        val dialog = store.dialog.value as CallDialog.Disconnect
        assertEquals("No SIM or SIM error", dialog.content.message)
    }

    @Test
    fun handoverToWifiFailedIsADialogUntilTheUserSaysNoMore() {
        store.screenShown(true)
        store.onHandoverToWifiFailed(1)
        assertEquals(CallDialog.HandoverToWifiFailed(1), store.dialog.value)
        store.setDoNotShowDialogForHandoffToWifiFailure(1, true)
        store.onDialogDismissed()
        store.onHandoverToWifiFailed(1)
        assertNull(store.dialog.value)
        assertEquals("Video call will remain on the mobile network. Standard data charges may apply.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun handoverToWifiFailedOutOfSightIsAToast() {
        store.screenShown(false)
        store.onHandoverToWifiFailed(1)
        assertNull(store.dialog.value)
        assertEquals("Video call will remain on the mobile network. Standard data charges may apply.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun internationalWarningOpensOnlyWhileWanted() {
        store.onInternationalCallOnWifi(2)
        assertEquals(CallDialog.InternationalCallOnWifi(2), store.dialog.value)
        // Cancel keeps the checkbox's choice, unchecked: no warning the next time.
        InternationalCallOnWifi.onNegativeButtonClick(SettingsStore(context), false, store, 2)
        assertNull(store.dialog.value)
        val again = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main), SettingsStore(context))
        again.onInternationalCallOnWifi(3)
        assertNull(again.dialog.value)
    }
}
