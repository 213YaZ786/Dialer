package com.yaz.dialer

import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Looper
import android.os.PowerManager
import android.telecom.CallAudioState
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AccelerometerListener
import com.yaz.dialer.core.call.AnswerProximitySensor
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.ProximityMode
import com.yaz.dialer.core.call.ProximitySensor
import com.yaz.dialer.core.call.PseudoScreenState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.SensorBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowDisplay

/**
 * LineageOS InCallUI's proximity rules, ported in core/call: ProximitySensor's updateProximitySensorMode over each
 * state of a call, onStateChange's off hook test, and AnswerProximitySensor's shouldUse and its pseudo black screen,
 * on Robolectric's PowerManager, DisplayManager and SensorManager.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/ProximitySensor.java#updateProximitySensorMode
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/AnswerProximitySensor.java#shouldUse
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ProximitySensorTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val sensorManager = context.getSystemService(SensorManager::class.java)

    @Before
    fun setUp() {
        shadowOf(powerManager).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, true)
        shadowOf(sensorManager).addSensor(SensorBuilder.newBuilder().setType(Sensor.TYPE_ACCELEROMETER).build())
        shadowOf(sensorManager).addSensor(SensorBuilder.newBuilder().setType(Sensor.TYPE_PROXIMITY).setMaximumRange(5f).build())
    }

    private fun mode(
        route: Int = CallAudioState.ROUTE_EARPIECE,
        video: Boolean = false,
        attemptingVideo: Boolean = false,
        rtt: Boolean = false,
        orientation: Int = AccelerometerListener.ORIENTATION_VERTICAL,
        uiShowing: Boolean = true,
        dialpad: Boolean = false,
        offhook: Boolean = true
    ) = ProximityMode(route, attemptingVideo, video, rtt, orientation, uiShowing, dialpad, offhook)

    private fun call(id: Int, phase: CallPhase, video: Boolean = false, connecting: Boolean = false) = CallInfo(
        id = id, phase = phase, name = null, number = "+33600000000", connectedAt = 0L, isConference = false,
        canHold = true, canMute = true, canMerge = false, canSwap = false, endedReason = null, sims = emptyList(),
        video = video, connecting = connecting
    )

    private fun calls(vararg c: CallInfo, route: AudioRoute? = null) = CallsState(calls = c.toList(), route = route)

    private fun setDisplayState(state: Int) {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        Shadow.extract<ShadowDisplay>(display).setState(state)
    }

    @Test
    fun earpieceOffHookHoldsTheLock() {
        assertTrue(mode().turnsOnProximitySensor())
        assertFalse(mode().screenOnImmediately())
    }

    @Test
    fun speakerBluetoothAndWiredReleaseAtOnce() {
        for (route in listOf(CallAudioState.ROUTE_SPEAKER, CallAudioState.ROUTE_BLUETOOTH, CallAudioState.ROUTE_WIRED_HEADSET)) {
            assertFalse(mode(route = route).turnsOnProximitySensor())
            assertTrue(mode(route = route).screenOnImmediately())
        }
    }

    @Test
    fun videoRttAndAVideoRequestRelease() {
        assertFalse(mode(video = true).turnsOnProximitySensor())
        assertFalse(mode(attemptingVideo = true).turnsOnProximitySensor())
        assertFalse(mode(rtt = true).turnsOnProximitySensor())
    }

    @Test
    fun horizontalOutsideTheScreenReleases() {
        assertFalse(mode(orientation = AccelerometerListener.ORIENTATION_HORIZONTAL, uiShowing = false).turnsOnProximitySensor())
    }

    @Test
    fun horizontalWithTheScreenShownKeepsTheLockAsTheModel() {
        // The model releases a horizontal phone only outside the call screen or with the dialpad.
        assertTrue(mode(orientation = AccelerometerListener.ORIENTATION_HORIZONTAL, uiShowing = true).turnsOnProximitySensor())
    }

    @Test
    fun horizontalWithTheDialpadReleases() {
        assertFalse(mode(orientation = AccelerometerListener.ORIENTATION_HORIZONTAL, dialpad = true).turnsOnProximitySensor())
    }

    @Test
    fun dialpadUprightKeepsTheLockAsTheModel() {
        assertTrue(mode(dialpad = true).turnsOnProximitySensor())
        assertTrue(mode(dialpad = true, orientation = AccelerometerListener.ORIENTATION_UNKNOWN).turnsOnProximitySensor())
    }

    @Test
    fun notOffHookNeverHolds() {
        assertFalse(mode(offhook = false).turnsOnProximitySensor())
    }

    @Test
    fun offHookFollowsTheInCallState() {
        assertFalse(ProximitySensor.isOffhook(calls()))
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.RINGING))))
        // A call waiting over an active call: the INCOMING state.
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.ACTIVE), call(2, CallPhase.RINGING))))
        // Answered here, still connecting: Telecom still says ringing.
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.DIALING, connecting = true))))
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.CHOOSE_SIM))))
        assertTrue(ProximitySensor.isOffhook(calls(call(1, CallPhase.DIALING))))
        assertTrue(ProximitySensor.isOffhook(calls(call(1, CallPhase.ACTIVE))))
        assertTrue(ProximitySensor.isOffhook(calls(call(1, CallPhase.ACTIVE), call(2, CallPhase.HOLDING))))
        // Only a held or an ended call: no live call.
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.HOLDING))))
        assertFalse(ProximitySensor.isOffhook(calls(call(1, CallPhase.ENDED))))
    }

    @Test
    fun theLockFollowsTheCallAndTheRoute() {
        val accelerometer = AccelerometerListener(context)
        val sensor = ProximitySensor(context, accelerometer)
        sensor.onInCallShowing(true)

        sensor.onStateChange(calls(call(1, CallPhase.RINGING)))
        assertFalse(sensor.isHeld)
        assertFalse(shadowOf(sensorManager).hasListener(accelerometer.sensorListener))

        sensor.onStateChange(calls(call(1, CallPhase.ACTIVE)))
        assertTrue(sensor.isHeld)
        assertTrue(shadowOf(sensorManager).hasListener(accelerometer.sensorListener))

        sensor.onAudioStateChanged(AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))
        assertFalse(sensor.isHeld)
        sensor.onAudioStateChanged(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"))
        assertTrue(sensor.isHeld)

        sensor.onStateChange(calls(call(1, CallPhase.ACTIVE, video = true)))
        assertFalse(sensor.isHeld)

        sensor.onStateChange(calls(call(1, CallPhase.ACTIVE)))
        assertTrue(sensor.isHeld)
        // Laid flat with the keypad open (the debounce over, 500 ms).
        sensor.onDialpadVisible(true)
        accelerometer.onSensorEvent(0.1, 0.1, 9.8)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600))
        assertFalse(sensor.isHeld)
        sensor.onDialpadVisible(false)
        assertTrue(sensor.isHeld)

        sensor.onStateChange(calls())
        assertFalse(sensor.isHeld)
        assertFalse(shadowOf(sensorManager).hasListener(accelerometer.sensorListener))

        sensor.onStateChange(calls(call(2, CallPhase.DIALING)))
        assertTrue(sensor.isHeld)
        sensor.tearDown()
        assertFalse(sensor.isHeld)
        assertFalse(shadowOf(sensorManager).hasListener(accelerometer.sensorListener))
    }

    @Test
    fun answerSensorOnlyForARingingCallWithTheDisplayOff() {
        setDisplayState(Display.STATE_OFF)
        assertTrue(AnswerProximitySensor.shouldUse(context, call(1, CallPhase.RINGING)))
        assertFalse(AnswerProximitySensor.shouldUse(context, call(1, CallPhase.ACTIVE)))
        assertFalse(AnswerProximitySensor.shouldUse(context, call(1, CallPhase.DIALING, connecting = true)))

        setDisplayState(Display.STATE_ON)
        assertFalse(AnswerProximitySensor.shouldUse(context, call(1, CallPhase.RINGING)))

        setDisplayState(Display.STATE_OFF)
        shadowOf(powerManager).setIsWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, false)
        assertFalse(AnswerProximitySensor.shouldUse(context, call(1, CallPhase.RINGING)))
    }

    @Test
    fun pseudoScreenGoesBlackNearAndCleansUpFar() {
        val proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        val pseudo = PseudoScreenState()
        val seen = mutableListOf<Boolean>()
        pseudo.addListener { seen += it }
        val answer = AnswerProximitySensor(context, 1, pseudo)
        assertTrue(answer.isHeld)

        shadowOf(sensorManager).sendSensorEventToListeners(SensorEventBuilder.newBuilder(proximity, floatArrayOf(0f)).build())
        assertFalse(pseudo.isOn())

        shadowOf(sensorManager).sendSensorEventToListeners(SensorEventBuilder.newBuilder(proximity, floatArrayOf(5f)).build())
        assertTrue(pseudo.isOn())
        assertFalse(answer.isHeld)
        assertTrue(seen == listOf(false, true))
    }

    @Test
    fun answerSensorCleansUpOnceTheCallStopsRinging() {
        val pseudo = PseudoScreenState()
        val answer = AnswerProximitySensor(context, 1, pseudo)
        answer.onDialerCallUpdate(calls(call(1, CallPhase.RINGING)))
        assertTrue(answer.isHeld)
        answer.onDialerCallUpdate(calls(call(1, CallPhase.ACTIVE)))
        assertFalse(answer.isHeld)
        assertTrue(pseudo.isOn())

        val gone = AnswerProximitySensor(context, 2, pseudo)
        gone.onDialerCallUpdate(calls())
        assertFalse(gone.isHeld)
    }
}
