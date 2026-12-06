package com.yaz.dialer.core.call

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.di.appModule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 21, the speaker in the ongoing call's notification, as LineageOS InCallUI's StatusBarNotifier
 * adds it (Apache-2.0): Speaker on from the earpiece or a wired headset, Speaker off on the speaker, none while
 * Bluetooth is there, for a call active, on hold or dialing; its PendingIntent explicit to CallActionReceiver and
 * immutable, as Hang up's. Pressed, the receiver sets the route as NotificationBroadcastReceiver#onReceive does:
 * the speaker, or the baseline Telecom takes for ROUTE_WIRED_OR_EARPIECE (the earpiece, else the wired headset).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#addSpeakerAction
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/NotificationBroadcastReceiver.java#onReceive
 * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallAudioRouteStateMachine.java#L2063-L2084
 * The notification read as IntentMatchingTest reads it (Robolectric's ShadowPendingIntent), the receiver's CallStore
 * from the app's Koin module as CallScreenSecurityTest starts it, its route recorded through CallStore's Controls.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class SpeakerActionTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    private val earpiece = AudioRoute(AudioRoute.Kind.EARPIECE, "Phone")
    private val speaker = AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker")
    private val wired = AudioRoute(AudioRoute.Kind.WIRED, "Wired headset")
    private val bluetooth = AudioRoute(AudioRoute.Kind.BLUETOOTH, "Car")

    // The routes the receiver asked for, as the bound InCallService would get them.
    private val applied = mutableListOf<AudioRoute>()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        store().controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) = Unit
            override fun applyRoute(route: AudioRoute) {
                applied += route
            }
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    private fun store(): CallStore = GlobalContext.get().get()

    private fun call(phase: CallPhase) = CallInfo(
        id = 7, phase = phase, name = "Ada", number = "+33612345678", connectedAt = 0L,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList()
    )

    private val speakerActions = setOf(CallNotifier.ACTION_TURN_ON_SPEAKER, CallNotifier.ACTION_TURN_OFF_SPEAKER)

    /** The speaker's action of the notification for [phase] on [route] among [routes], or none. */
    private fun speakerAction(route: AudioRoute?, routes: List<AudioRoute>, phase: CallPhase = CallPhase.ACTIVE): Notification.Action? {
        val note = CallNotifier(app).build(CallsState(listOf(call(phase)), route = route, routes = routes), screenShown = false)!!
        val found = note.actions.orEmpty().filter { saved(it.actionIntent).action in speakerActions }
        assertTrue(found.size <= 1)
        return found.firstOrNull()
    }

    private fun saved(pending: PendingIntent): Intent = shadowOf(pending).savedIntent

    private fun assertOurs(action: Notification.Action, expected: String) {
        val intent = saved(action.actionIntent)
        assertEquals(expected, intent.action)
        assertEquals(CallActionReceiver::class.java.name, intent.component?.className)
        assertEquals(7, intent.getIntExtra(CallNotifier.EXTRA_CALL, -1))
        assertTrue(shadowOf(action.actionIntent).isBroadcast)
        assertTrue((shadowOf(action.actionIntent).flags and PendingIntent.FLAG_IMMUTABLE) != 0)
    }

    @Test
    fun theEarpieceOffersSpeakerOn() {
        val action = speakerAction(earpiece, listOf(earpiece, speaker))!!
        assertEquals("Speaker", action.title.toString())
        assertOurs(action, CallNotifier.ACTION_TURN_ON_SPEAKER)
    }

    @Test
    fun aWiredHeadsetOffersSpeakerOn() {
        val action = speakerAction(wired, listOf(wired, speaker))!!
        assertEquals("Speaker", action.title.toString())
        assertOurs(action, CallNotifier.ACTION_TURN_ON_SPEAKER)
    }

    @Test
    fun theSpeakerOffersEarpiece() {
        val action = speakerAction(speaker, listOf(earpiece, speaker))!!
        assertEquals("Earpiece", action.title.toString())
        assertOurs(action, CallNotifier.ACTION_TURN_OFF_SPEAKER)
    }

    @Test
    fun bluetoothPresentOffersNone() {
        assertEquals(null, speakerAction(earpiece, listOf(earpiece, speaker, bluetooth)))
        assertEquals(null, speakerAction(speaker, listOf(earpiece, speaker, bluetooth)))
        assertEquals(null, speakerAction(bluetooth, listOf(earpiece, speaker, bluetooth)))
    }

    @Test
    fun onHoldAndDialingOfferIt() {
        assertEquals(CallNotifier.ACTION_TURN_ON_SPEAKER, saved(speakerAction(earpiece, listOf(earpiece, speaker), CallPhase.HOLDING)!!.actionIntent).action)
        assertEquals(CallNotifier.ACTION_TURN_OFF_SPEAKER, saved(speakerAction(speaker, listOf(earpiece, speaker), CallPhase.DIALING)!!.actionIntent).action)
    }

    @Test
    fun noRouteKnownRingingOrChoosingASimOfferNone() {
        assertEquals(null, speakerAction(null, emptyList()))
        assertEquals(null, speakerAction(earpiece, listOf(earpiece, speaker), CallPhase.RINGING))
        assertEquals(null, speakerAction(earpiece, listOf(earpiece, speaker), CallPhase.CHOOSE_SIM))
    }

    private fun press(action: String) =
        CallActionReceiver().onReceive(app, Intent(app, CallActionReceiver::class.java).setAction(action).putExtra(CallNotifier.EXTRA_CALL, 7))

    @Test
    fun speakerOnRoutesToTheSpeaker() {
        store().setAudio(false, earpiece, listOf(earpiece, speaker))
        press(CallNotifier.ACTION_TURN_ON_SPEAKER)
        assertEquals(listOf(speaker), applied)
    }

    @Test
    fun speakerOffRoutesToTheEarpieceElseTheWiredHeadset() {
        store().setAudio(false, speaker, listOf(earpiece, speaker))
        press(CallNotifier.ACTION_TURN_OFF_SPEAKER)
        assertEquals(listOf(earpiece), applied)

        applied.clear()
        store().setAudio(false, speaker, listOf(wired, speaker))
        press(CallNotifier.ACTION_TURN_OFF_SPEAKER)
        assertEquals(listOf(wired), applied)
    }
}
