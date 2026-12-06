package com.yaz.dialer.core.call

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * A wait ";" of the number dialled (requests.md point 16): Telecom's Call.Callback#onPostDialWait puts the digits it
 * holds back in the call's state, and the user's answer, CallStore.postDialContinue, takes them out and reaches
 * Telecom, as LineageOS InCallUI's TelecomAdapter#postDialContinue does; the call's end drops them, as
 * PostCharDialogActivity#onDisconnect; a hold keeps them, Telecom still waiting.
 * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/telecomm/java/android/telecom/Call.java#L1369-L1378
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/call/TelecomAdapter.java#postDialContinue
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/PostCharDialogActivity.java#onDisconnect
 * The Telecom call is made as SettingsBothWaysTest makes it (its hidden constructor, then ShadowCall's details), with
 * an InCallAdapter over a stand-in IInCallAdapter that records each answer, and the wait handed to it as Telecom's
 * InCallService hands one (Call's internalSetPostDialWait, which posts onPostDialWait on the callback's handler).
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowCall.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class PostDialWaitTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // An outgoing call added reports the shortcut's usage on its own worker (CallList#onCallAdded): it ends inside the
    // test, as IntelliJ's CoroutinesTestUtil waits for a scope's children (core/shortcuts' awaitShortcutWork).
    // https://github.com/JetBrains/intellij-community/blob/master/platform/testFramework/src/com/intellij/testFramework/utils/coroutines/CoroutinesTestUtil.kt
    @After
    fun shortcutWorkEnds() = awaitShortcutWork()

    // What Telecom was told: each postDialContinue's proceed, in order.
    private val answers = mutableListOf<Boolean>()

    /** android.telecom.InCallAdapter over a stand-in for Telecom's IInCallAdapter binder, recording postDialContinue. */
    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "postDialContinue" -> answers += args!![1] as Boolean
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

    private fun details(state: Int): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(state)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        return details
    }

    /** A Telecom call: its hidden constructor (Phone, id, InCallAdapter, package, target SDK), then its details. */
    private fun telecomCall(): Call {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details(Call.STATE_ACTIVE))
        return call
    }

    /** Telecom reaching a wait: the digits after it, handed to the call. */
    private fun postDialWait(call: Call, remainingPostDialSequence: String) {
        ReflectionHelpers.callInstanceMethod<Any?>(
            call, "internalSetPostDialWait", ReflectionHelpers.ClassParameter.from(String::class.java, remainingPostDialSequence)
        )
        idle()
    }

    private fun store(): CallStore = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SettingsStore(context))

    private fun CallStore.waiting(): String? = state.value.calls.single().postDialWait

    // The digits appear in the call's state; Send gives them to Telecom and they go; a second wait, Don't send, the same.
    @Test
    fun aWaitAppearsAndGoesOnceAnswered() {
        val store = store()
        val call = telecomCall()
        store.add(call)
        idle()
        val id = store.state.value.calls.single().id
        assertNull(store.waiting())

        postDialWait(call, "1234#")
        assertEquals("1234#", store.waiting())

        store.postDialContinue(id, true)
        idle()
        assertNull(store.waiting())
        assertEquals(listOf(true), answers)

        postDialWait(call, "5678")
        assertEquals("5678", store.waiting())
        store.postDialContinue(id, false)
        idle()
        assertNull(store.waiting())
        assertEquals(listOf(true, false), answers)
    }

    // On hold Telecom still waits, so the question stays; the call's end drops it, with nothing sent.
    @Test
    fun aHoldKeepsItTheEndDropsIt() {
        val store = store()
        val call = telecomCall()
        store.add(call)
        idle()
        postDialWait(call, "1234#")

        val shadow = Shadow.extract<ShadowCall>(call)
        shadow.setDetails(details(Call.STATE_HOLDING))
        shadow.triggerStateChanged(Call.STATE_HOLDING)
        idle()
        assertEquals("1234#", store.waiting())

        shadow.setDetails(details(Call.STATE_DISCONNECTED))
        shadow.triggerStateChanged(Call.STATE_DISCONNECTED)
        idle()
        assertNull(store.waiting())
        assertTrue(answers.isEmpty())

        store.remove(call)
        idle()
    }
}
