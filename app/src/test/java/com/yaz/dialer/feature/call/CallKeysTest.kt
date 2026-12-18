package com.yaz.dialer.feature.call

import android.Manifest
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.telecom.Call
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.content.ClipData
import android.content.ClipboardManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import com.yaz.dialer.feature.dialpad.DigitsEditText
import org.junit.Assert.assertFalse
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.di.appModule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * Requests.md point 27, the keys during a call: the call screen's onKeyDown and onKeyUp as LineageOS InCallUI's
 * InCallActivity's. MUTE turns the microphone off, then on; CALL answers a ringing call as audio (InCallPresenter's
 * handleCallKey); CAMERA is consumed; with the keypad shown, a key's down plays its DTMF tone and its up stops it
 * (DtmfKeyListener through DialpadFragment's onDialerKeyDown and onDialerKeyUp, DialpadPresenter's processDtmf and
 * stopDtmf), and without it no tone goes.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onKeyDown
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onKeyUp
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DtmfKeyListener.java#DtmfKeyListener
 * The activity runs on the app's Koin module as CallScreenSecurityTest's; the Telecom call is made as PostDialWaitTest
 * makes it, with an InCallAdapter over a stand-in IInCallAdapter recording what Telecom is asked; the keys go through
 * the activity's window, as Android dispatches a keyboard's keys.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h914dp-420dpi")
class CallKeysTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private lateinit var store: CallStore

    // What Telecom was asked for the call: each IInCallAdapter method, with its argument after the call's id.
    private val told = mutableListOf<Pair<String, Any?>>()

    // What the InCallService was asked of the microphone (CallStore.Controls), answered as Telecom answers it.
    private val mutes = mutableListOf<Boolean>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        store = GlobalContext.get().get()
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                mutes += muted
                store.setAudio(muted, null, emptyList())
            }

            override fun applyRoute(route: AudioRoute) = Unit
        }
    }

    @After
    fun stopKoinAgain() {
        stopKoin()
        awaitShortcutWork()
    }

    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> return@newProxyInstance System.identityHashCode(proxy)
                "equals" -> return@newProxyInstance proxy === args?.get(0)
                "toString" -> return@newProxyInstance "IInCallAdapter"
                else -> told += method.name to args?.getOrNull(1)
            }
            null
        }
        val constructor = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder)
        constructor.isAccessible = true
        return constructor.newInstance(telecom)
    }

    /** A Telecom call in [state] given to the store, as Telecom gives it to the InCallService. */
    private fun call(state: Int, direction: Int): Call {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(direction)
            .setState(state)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), app.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        store.add(call)
        idle()
        return call
    }

    /** A keyboard's key going [action] in the call screen's window; whether it was handled. */
    private fun key(scenario: ActivityScenario<CallActivity>, action: Int, keyCode: Int): Boolean {
        var handled = false
        scenario.onActivity { handled = it.dispatchKeyEvent(KeyEvent(action, keyCode)) }
        compose.waitForIdle()
        return handled
    }

    @Test
    fun muteTurnsTheMicrophoneOffThenOn() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            assertTrue(key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MUTE))
            key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MUTE)
            assertTrue(key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MUTE))
            key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MUTE)
            assertEquals(listOf(true, false), mutes)
        }
    }

    @Test
    fun theKeypadSendsTonesFromTheKeyboard() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            // The keypad hidden: a digit plays no tone.
            key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_5)
            key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_5)
            assertEquals(emptyList<Pair<String, Any?>>(), told.filter { it.first.contains("Dtmf") })

            compose.onNodeWithContentDescription("Keypad").performClick()
            compose.waitForIdle()
            assertTrue(key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_5))
            assertEquals(listOf("playDtmfTone" to '5'), told.filter { it.first.contains("Dtmf") })
            assertTrue(key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_5))
            key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_POUND)
            key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_POUND)
            assertEquals(
                listOf("playDtmfTone" to '5', "stopDtmfTone" to null, "playDtmfTone" to '#', "stopDtmfTone" to null),
                told.filter { it.first.contains("Dtmf") }
            )
        }
    }

    private fun field(view: View): DigitsEditText? {
        if (view is DigitsEditText) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) field(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun plays() = told.filter { it.first == "playDtmfTone" }.size

    // Point 180: the in-call field's long press shows the cursor, so Android's toolbar offers Paste on an empty field.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#onLongClick
    @Test
    fun aLongClickOnTheEmptyFieldShowsTheCursor() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Keypad").performClick()
            compose.waitForIdle()
            scenario.onActivity {
                val digits = field(it.window.decorView)!!
                assertFalse(digits.isCursorVisible)
                digits.performLongClick()
                assertTrue(digits.isCursorVisible)
            }
        }
    }

    // Point 181: the field owns its text; what Android's toolbar cuts leaves the state too, so a paste is not added to it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#getDtmfText
    @Test
    fun cutThenPasteReadsOnceAndSendsThreeTones() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Keypad").performClick()
            compose.waitForIdle()
            for (k in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3)) {
                key(scenario, KeyEvent.ACTION_DOWN, k)
                key(scenario, KeyEvent.ACTION_UP, k)
            }
            var digits: DigitsEditText? = null
            scenario.onActivity { digits = field(it.window.decorView) }
            assertEquals("123", digits!!.text.toString())
            val typedPlays = plays()
            scenario.onActivity {
                digits!!.onTextContextMenuItem(android.R.id.selectAll)
                digits!!.onTextContextMenuItem(android.R.id.cut)
            }
            compose.waitForIdle()
            assertEquals("", digits!!.text.toString())
            assertEquals(typedPlays, plays())
            scenario.onActivity {
                app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "123"))
                digits!!.onTextContextMenuItem(android.R.id.paste)
            }
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5))
            compose.waitForIdle()
            assertEquals("123", digits!!.text.toString())
            assertEquals(3, plays() - typedPlays)
        }
    }

    @Test
    fun callAnswersARingingCallAsAudio() {
        call(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            assertTrue(key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CALL))
            assertTrue(key(scenario, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CALL))
            assertEquals(listOf("answerCall" to VideoProfile.STATE_AUDIO_ONLY), told.filter { it.first == "answerCall" })
        }
    }

    // Point 84: a second call ringing in front of the first, the first one's answer sensor is cleaned up before the new
    // one replaces it (AnswerProximitySensor's cleanup: its lock released). The display off and the proximity sensor
    // as ProximitySensorTest sets them; the state handed to the activity's onCallsChanged as its collector does.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answerproximitysensor/AnswerProximitySensor.java#cleanup
    @Test
    fun theAnswerSensorReplacedIsCleanedUp() {
        val power = app.getSystemService(android.os.PowerManager::class.java)
        shadowOf(power).setIsWakeLockLevelSupported(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, true)
        val sensors = app.getSystemService(android.hardware.SensorManager::class.java)
        shadowOf(sensors).addSensor(
            org.robolectric.shadows.SensorBuilder.newBuilder().setType(android.hardware.Sensor.TYPE_PROXIMITY).setMaximumRange(5f).build()
        )
        val display = app.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
        Shadow.extract<org.robolectric.shadows.ShadowDisplay>(display).setState(android.view.Display.STATE_OFF)
        call(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val first = ReflectionHelpers.getField<com.yaz.dialer.core.call.AnswerProximitySensor?>(activity, "answerProximitySensor")!!
                assertTrue(first.isHeld)
                val ringing = store.state.value.calls.single()
                val second = ringing.copy(id = ringing.id + 100)
                val onCallsChanged = CallActivity::class.java.getDeclaredMethod("onCallsChanged", com.yaz.dialer.core.call.CallsState::class.java)
                onCallsChanged.isAccessible = true
                onCallsChanged.invoke(activity, com.yaz.dialer.core.call.CallsState(calls = listOf(second, ringing)))
                val replaced = ReflectionHelpers.getField<com.yaz.dialer.core.call.AnswerProximitySensor?>(activity, "answerProximitySensor")!!
                assertTrue(replaced !== first)
                org.junit.Assert.assertFalse(first.isHeld)
                assertTrue(replaced.isHeld)
            }
        }
    }

    @Test
    fun cameraIsConsumed() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            assertTrue(key(scenario, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CAMERA))
        }
    }
}
