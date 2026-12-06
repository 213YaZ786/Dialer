package com.yaz.dialer.core.call

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.data.settings.Settings
import com.yaz.dialer.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.shadows.ShadowSystem
import org.robolectric.shadows.ShadowVibrator
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/**
 * Requests.md point 24, the vibrations: LineageOS InCallUI's InCallVibrationHandler as CallStore runs it, its
 * decisions per call state and switch, its 45-second mark on the paused main looper, and nothing left posted once the
 * last call has gone (InCallPresenter's tearDown).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallVibrationHandler.java#InCallVibrationHandler
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#tearDown
 * The Telecom calls are made as PostDialWaitTest makes them (the hidden constructor, then ShadowCall's details) and
 * moved by ShadowCall's triggerStateChanged; the vibrations are read from ShadowVibrator, which keeps the last
 * waveform's segments; the app's classes are instrumented so their clock is the looper's, as ScreenshotBase's.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36], instrumentedPackages = ["com.yaz.dialer"])
class InCallVibrationHandlerTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun idleFor(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private lateinit var settings: SettingsStore
    private lateinit var store: CallStore

    @Before
    fun clock() {
        SystemClock.setCurrentTimeMillis(1_796_299_200_000L)
        settings = SettingsStore(context)
        store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), settings)
        vibrations()
    }

    @After
    fun shortcutWorkEnds() = awaitShortcutWork()

    private fun switches(transform: (Settings) -> Settings) = settings.update(transform)

    /** The last vibration's pattern since the last read (its waveform's step durations), null for none. */
    private fun vibrations(): List<Long>? {
        val segments: MutableList<Any> = ReflectionHelpers.getStaticField(ShadowVibrator::class.java, "vibrationEffectSegments")
        val pattern = segments.map { ReflectionHelpers.callInstanceMethod<Long>(it, "getDuration") }
        segments.clear()
        return pattern.takeIf { it.isNotEmpty() }
    }

    private var ids = 0

    private fun details(state: Int, direction: Int, connectTimeMillis: Long = 0, cause: Int? = null): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(direction)
            .setState(state)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mConnectTimeMillis", connectTimeMillis)
        if (cause != null) ReflectionHelpers.setField(details, "mDisconnectCause", DisconnectCause(cause))
        return details
    }

    /** A Telecom call added to the store: its hidden constructor (Phone, id, InCallAdapter, package, target SDK). */
    private fun added(details: Call.Details): Call {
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

    /** Telecom moving the call to [details]' state. */
    private fun moved(call: Call, details: Call.Details) {
        Shadow.extract<ShadowCall>(call).setDetails(details)
        Shadow.extract<ShadowCall>(call).triggerStateChanged(details.state)
        idle()
    }

    // The app's clock: its instrumented System.currentTimeMillis answers ShadowSystem's, the looper's wall clock.
    private val now: Long get() = ShadowSystem.currentTimeMillis()

    /** A call this phone places, answered now: active with the connect time of now. */
    private fun answeredOutgoing(connectTimeMillis: Long = now): Call {
        val call = added(details(Call.STATE_DIALING, Call.Details.DIRECTION_OUTGOING))
        moved(call, details(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING, connectTimeMillis))
        return call
    }

    // KEY_VIBRATE_OUTGOING on: the call going out answered vibrates 100, pause 200; off, nothing.
    @Test
    fun outgoingAnsweredVibratesWhenOn() {
        switches { it.copy(vibrateOnAnswer = true) }
        answeredOutgoing()
        assertEquals(listOf(0L, 100L, 200L, 0L), vibrations())
    }

    @Test
    fun outgoingAnsweredStaysStillWhenOff() {
        switches { it.copy(vibrateOnAnswer = false) }
        answeredOutgoing()
        assertNull(vibrations())
    }

    // Active for 200 ms or more when first seen (the screen opened on a call already going): no vibration.
    @Test
    fun outgoingAlreadyConnectedStaysStill() {
        switches { it.copy(vibrateOnAnswer = true) }
        answeredOutgoing(connectTimeMillis = now - 1_000)
        assertNull(vibrations())
    }

    // A call received never vibrates on answer.
    @Test
    fun incomingAnsweredStaysStill() {
        switches { it.copy(vibrateOnAnswer = true, vibrate45Secs = true) }
        val call = added(details(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING))
        moved(call, details(Call.STATE_ACTIVE, Call.Details.DIRECTION_INCOMING, now))
        assertNull(vibrations())
        idleFor(120_000)
        assertNull(vibrations())
    }

    // KEY_VIBRATE_45SECS: a 70 ms vibration at the 45 second mark, then each minute after it, until the call ends.
    @Test
    fun everyMinuteAtTheFortyFifthSecond() {
        switches { it.copy(vibrateOnAnswer = false, vibrate45Secs = true) }
        val call = answeredOutgoing()
        idleFor(44_900)
        assertNull(vibrations())
        idleFor(200)
        assertEquals(listOf(0L, 70L, 0L, 0L), vibrations())
        idleFor(59_800)
        assertNull(vibrations())
        idleFor(200)
        assertEquals(listOf(0L, 70L, 0L, 0L), vibrations())

        moved(call, details(Call.STATE_DISCONNECTED, Call.Details.DIRECTION_OUTGOING, call.details.connectTimeMillis, DisconnectCause.LOCAL))
        idleFor(180_000)
        assertNull(vibrations())
    }

    // Answered 50 s into its minute (a screen opened late): the next mark is the next minute's 45th second.
    @Test
    fun pastTheMarkWaitsForTheNextMinute() {
        switches { it.copy(vibrateOnAnswer = false, vibrate45Secs = true) }
        answeredOutgoing(connectTimeMillis = now - 50_000)
        idleFor(54_900)
        assertNull(vibrations())
        idleFor(200)
        assertEquals(listOf(0L, 70L, 0L, 0L), vibrations())
    }

    @Test
    fun everyMinuteOffStaysStill() {
        switches { it.copy(vibrateOnAnswer = false, vibrate45Secs = false) }
        answeredOutgoing()
        idleFor(180_000)
        assertNull(vibrations())
    }

    // KEY_VIBRATE_CALL_WAITING: a second call ringing during an active one vibrates 200, pause 300, 500; off, nothing.
    @Test
    fun callWaitingVibratesWhenOn() {
        switches { it.copy(vibrateOnAnswer = false, vibrateCallWaiting = true) }
        answeredOutgoing()
        added(details(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING))
        assertEquals(listOf(0L, 200L, 300L, 500L), vibrations())
    }

    @Test
    fun callWaitingStaysStillWhenOff() {
        switches { it.copy(vibrateOnAnswer = false, vibrateCallWaiting = false) }
        answeredOutgoing()
        added(details(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING))
        assertNull(vibrations())
    }

    // KEY_VIBRATE_HANGUP: the other side hanging up after half a second vibrates 50, pause 100, 50; hanging up here
    // (LOCAL, or still DISCONNECTING) or within half a second, nothing; off, nothing.
    @Test
    fun hangUpByTheOtherSideVibratesWhenOn() {
        switches { it.copy(vibrateOnAnswer = false, vibrateHangup = true) }
        val call = answeredOutgoing()
        idleFor(10_000)
        moved(call, details(Call.STATE_DISCONNECTED, Call.Details.DIRECTION_OUTGOING, call.details.connectTimeMillis, DisconnectCause.REMOTE))
        assertEquals(listOf(0L, 50L, 100L, 50L), vibrations())
    }

    @Test
    fun hangUpHereStaysStill() {
        switches { it.copy(vibrateOnAnswer = false, vibrateHangup = true) }
        val local = answeredOutgoing()
        idleFor(10_000)
        moved(local, details(Call.STATE_DISCONNECTED, Call.Details.DIRECTION_OUTGOING, local.details.connectTimeMillis, DisconnectCause.LOCAL))
        assertNull(vibrations())
        store.remove(local)
        idle()

        val disconnecting = answeredOutgoing()
        idleFor(10_000)
        moved(disconnecting, details(Call.STATE_DISCONNECTING, Call.Details.DIRECTION_OUTGOING, disconnecting.details.connectTimeMillis))
        assertNull(vibrations())
    }

    @Test
    fun hangUpWithinHalfASecondStaysStill() {
        switches { it.copy(vibrateOnAnswer = false, vibrateHangup = true) }
        val call = answeredOutgoing()
        idleFor(300)
        moved(call, details(Call.STATE_DISCONNECTED, Call.Details.DIRECTION_OUTGOING, call.details.connectTimeMillis, DisconnectCause.REMOTE))
        assertNull(vibrations())
    }

    @Test
    fun hangUpOffStaysStill() {
        switches { it.copy(vibrateOnAnswer = false, vibrateHangup = false) }
        val call = answeredOutgoing()
        idleFor(10_000)
        moved(call, details(Call.STATE_DISCONNECTED, Call.Details.DIRECTION_OUTGOING, call.details.connectTimeMillis, DisconnectCause.REMOTE))
        assertNull(vibrations())
    }

    // The last call gone from Telecom (removed while still active): nothing stays posted, no mark comes after it.
    @Test
    fun nothingLeftOnceTheCallsAreGone() {
        switches { it.copy(vibrateOnAnswer = false, vibrate45Secs = true) }
        val call = answeredOutgoing()
        store.remove(call)
        idleFor(600_000)
        assertNull(vibrations())
        assertEquals(Duration.ZERO, shadowOf(Looper.getMainLooper()).nextScheduledTaskTime)
    }
}
