package com.yaz.dialer

import android.Manifest
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.PostCall
import com.yaz.dialer.data.settings.SettingsStore
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder

/**
 * Requests.md point 77, PostCall's conditions each way, as LineageOS Dialer's shouldPromptUserToSendMessage reads them:
 * the disconnect and connect times known, the SIM ready, under 30 s since the disconnect, an unanswered call or one
 * under 35 s, a number, the hang up pressed by the user, not a helpline; and the prompt shown once.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#shouldPromptUserToSendMessage
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#promptUserForMessageIfNecessary
 * The SIM of France (MCC 208) shadowed as SensitivePhoneNumbersTest shadows it, Robolectric's ShadowTelephonyManager
 * giving the SIM's state; the clock is PostCall's own, set here.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class PostCallTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private var now = 1_000_000_000L

    private val number = "+33612345678"

    @Before
    fun setUp() {
        PostCall.clear()
        PostCall.clock = { now }
        shadowOf(context).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        simState(TelephonyManager.SIM_STATE_READY)
    }

    @After
    fun tearDown() {
        // The launcher shortcut's work an outgoing call starts (CallStore.add), ended before Robolectric's reset.
        com.yaz.dialer.core.shortcuts.awaitShortcutWork()
        PostCall.clear()
        PostCall.clock = System::currentTimeMillis
    }

    private fun simState(state: Int) = shadowOf(context.getSystemService(TelephonyManager::class.java)).setSimState(state)

    private fun franceSim() {
        val subs = context.getSystemService(SubscriptionManager::class.java)
        val sim = SubscriptionInfoBuilder.newBuilder().setId(1).setMcc("208").setCountryIso("fr").buildSubscriptionInfo()
        shadowOf(subs).setActiveSubscriptionInfos(sim)
    }

    /** An outgoing call to [to] connected at [connectedAt] (0 unanswered), ended now, hung up by the user if [pressed]. */
    private fun call(to: String? = number, connectedAt: Long = now - 10_000, pressed: Boolean = true) {
        if (pressed) PostCall.onDisconnectPressed()
        PostCall.onCallDisconnected(to, connectedAt)
    }

    @Test
    fun aShortCallTheUserHungUp_promptsOnce() {
        call()
        now += 5_000
        assertEquals(number, PostCall.promptUserForMessageIfNecessary(context))
        // The disconnect time removed once shown: the next resume says nothing, and clears.
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
    }

    @Test
    fun theHangUpNotPressed_noPrompt() {
        call(pressed = false)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun under30Seconds_prompts_31SecondsAfter_not() {
        call()
        now += 29_999
        assertTrue(PostCall.shouldPromptUserToSendMessage(context))
        now += 1_001
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun a40SecondCall_noPrompt_a34SecondOne_prompts() {
        call(connectedAt = now - 40_000)
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
        PostCall.clear()
        call(connectedAt = now - 34_000)
        assertTrue(PostCall.shouldPromptUserToSendMessage(context))
    }

    @Test
    fun anUnansweredCall_prompts() {
        call(connectedAt = 0)
        assertEquals(number, PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun noCallRecorded_noPrompt() {
        // An incoming call is never recorded (CallStore's onDisconnect): only the hang up pressed.
        PostCall.onDisconnectPressed()
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun noNumber_noPrompt() {
        call(to = null)
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
    }

    @Test
    fun aHelplineWithAFrenchSim_noPrompt_anOrdinaryNumber_prompts() {
        franceSim()
        call(to = "3919")
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
        PostCall.clear()
        call()
        assertTrue(PostCall.shouldPromptUserToSendMessage(context))
    }

    @Test
    fun theSimNotReady_noPrompt() {
        simState(TelephonyManager.SIM_STATE_ABSENT)
        call()
        assertFalse(PostCall.shouldPromptUserToSendMessage(context))
        simState(TelephonyManager.SIM_STATE_READY)
        assertTrue(PostCall.shouldPromptUserToSendMessage(context))
    }

    @Test
    fun clear_forgetsTheCall() {
        call()
        PostCall.clear()
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    // CallStore's hooks, InCallPresenter#onDisconnect's condition and CallCardPresenter#onEndCallClicked, on a Telecom
    // call made as SensitiveCallLogTest makes it, its Call.Callback told the call disconnected as Telecom tells it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onDisconnect
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/SensitiveCallLogTest.kt#ringing

    @Test
    fun anOutgoingCallHungUp_prompts() {
        ended(number, Call.Details.DIRECTION_OUTGOING, hangUp = true)
        assertEquals(number, PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun anOutgoingCallTheOtherSideEnded_noPrompt() {
        ended(number, Call.Details.DIRECTION_OUTGOING, hangUp = false)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun anIncomingCall_isNeverRecorded() {
        ended(number, Call.Details.DIRECTION_INCOMING, hangUp = true)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun aSecretCodeOrAShortNumber_isNeverRecorded() {
        ended("*#*#4636#*#*", Call.Details.DIRECTION_OUTGOING, hangUp = true)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
        ended("3919", Call.Details.DIRECTION_OUTGOING, hangUp = true)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
    }

    @Test
    fun aHiddenNumber_neverPrompts() {
        ended(number, Call.Details.DIRECTION_OUTGOING, hangUp = true, presentation = TelecomManager.PRESENTATION_RESTRICTED)
        assertNull(PostCall.promptUserForMessageIfNecessary(context))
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

    private fun details(to: String, direction: Int, state: Int, presentation: Int): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(direction)
            .setState(state)
            .setHandle(Uri.fromParts("tel", to, null))
            .setConnectTimeMillis(now - 10_000)
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", presentation)
        return details
    }

    /**
     * A Telecom call with [to], connected 10 s ago, hung up by the user if [hangUp], then disconnected: its hidden
     * constructor (Phone, id, InCallAdapter, package, target SDK), its details, and CallStore's callback told.
     */
    private fun ended(to: String, direction: Int, hangUp: Boolean, presentation: Int = TelecomManager.PRESENTATION_ALLOWED) {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details(to, direction, Call.STATE_ACTIVE, presentation))
        val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SettingsStore(context))
        store.add(call)
        idle()
        if (hangUp) store.hangUp(store.state.value.calls.single().id)
        Shadow.extract<ShadowCall>(call).setDetails(details(to, direction, Call.STATE_DISCONNECTED, presentation))
        val callbacks = ReflectionHelpers.getField<HashMap<Int, Call.Callback>>(store, "callbacks")
        callbacks.values.single().onStateChanged(call, Call.STATE_DISCONNECTED)
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
