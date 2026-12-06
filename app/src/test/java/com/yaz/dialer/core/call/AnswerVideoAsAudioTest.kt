package com.yaz.dialer.core.call

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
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
 * A ringing video call answered as audio (requests.md point 23): the call screen's Audio only reaches
 * CallStore.onAnswerCallback(answerVideoAsAudio = true), which answers with VideoProfile.STATE_AUDIO_ONLY, as LineageOS
 * InCallUI's AnswerScreenPresenter#onAnswerCallback; Answer, and the notification's Answer (CallStore.answer alone),
 * answer with the state Telecom offered, as DialerCall#answer() takes the call's own.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/AnswerScreenPresenter.java#onAnswerCallback
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#answer
 * The Telecom call is made as PostDialWaitTest makes it (its hidden constructor, then ShadowCall's details), with an
 * InCallAdapter over a stand-in IInCallAdapter that records the video state of each answerCall Telecom is asked for
 * (Call#answer(int) calls InCallAdapter#answerCall(callId, videoState)).
 * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/telecomm/java/android/telecom/Call.java#answer
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class AnswerVideoAsAudioTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // What Telecom was told: the video state of each answerCall, in order.
    private val answers = mutableListOf<Int>()

    /** android.telecom.InCallAdapter over a stand-in for Telecom's IInCallAdapter binder, recording answerCall. */
    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "answerCall" -> answers += args!![1] as Int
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

    private fun details(videoState: Int): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_INCOMING)
            .setState(Call.STATE_RINGING)
            .setVideoState(videoState)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        return details
    }

    /** A ringing Telecom call offered with [videoState]: its hidden constructor (Phone, id, InCallAdapter, package, target SDK). */
    private fun ringing(videoState: Int): Call {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details(videoState))
        return call
    }

    private fun store(): CallStore = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SettingsStore(context))

    // Audio only: a video call answered with STATE_AUDIO_ONLY.
    @Test
    fun audioOnlyAnswersWithAudioOnly() {
        val store = store()
        store.add(ringing(VideoProfile.STATE_BIDIRECTIONAL))
        idle()
        store.onAnswerCallback(store.state.value.calls.single().id, answerVideoAsAudio = true)
        idle()
        assertEquals(listOf(VideoProfile.STATE_AUDIO_ONLY), answers)
    }

    // Answer: the video call answered with the state offered, both ways.
    @Test
    fun answerAnswersWithTheOfferedState() {
        val store = store()
        store.add(ringing(VideoProfile.STATE_BIDIRECTIONAL))
        idle()
        store.onAnswerCallback(store.state.value.calls.single().id, answerVideoAsAudio = false)
        idle()
        assertEquals(listOf(VideoProfile.STATE_BIDIRECTIONAL), answers)
    }

    // The notification's Answer and the island's (CallStore.answer with no state): as offered, a one way video too.
    @Test
    fun answerAloneTakesTheOfferedState() {
        val store = store()
        store.add(ringing(VideoProfile.STATE_RX_ENABLED))
        idle()
        store.answer(store.state.value.calls.single().id)
        idle()
        assertEquals(listOf(VideoProfile.STATE_RX_ENABLED), answers)
    }

    // An audio call stays audio either way.
    @Test
    fun anAudioCallStaysAudio() {
        val store = store()
        store.add(ringing(VideoProfile.STATE_AUDIO_ONLY))
        idle()
        val id = store.state.value.calls.single().id
        store.onAnswerCallback(id, answerVideoAsAudio = false)
        idle()
        assertEquals(listOf(VideoProfile.STATE_AUDIO_ONLY), answers)
    }
}
