package com.yaz.dialer.screenshot

import android.app.Application
import android.app.Notification
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallNotifier
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.call.DialpadPresenter
import com.yaz.dialer.feature.call.IncomingChoice
import com.yaz.dialer.feature.dialpad.DigitsEditText
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Requests.md points 106, 107, 108 and 110, the call's actions as LineageOS InCallUI has them (Apache-2.0), proved on
 * the app's own screens in CallWindowBehaviourTest's frame (the theme, the look, the ground) and CallNetworkLineTest's
 * call: Answer, Decline and End & answer act in the tap, once (AnswerFragment#acceptCallByUser, #rejectCall,
 * #performAnswerAndRelease); the whole button takes the tap, its label never changes, its description says the state
 * (CheckableLabeledButton#init, ButtonController's MuteButtonController); the keypad keeps its digits across Hide
 * (InCallActivity#showDialpadFragment, DialpadFragment#getDtmfText); a video call's notice answers as video
 * (StatusBarNotifier#addVideoCallAction); "On hold" only for a held call behind (InCallFragment#setSecondary, the
 * answer screen's empty AnswerFragment#setSecondary).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#Frame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallNetworkLineTest.kt#call
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class CallActionsBehaviourTest : ScreenshotBase() {

    private val store: CallStore get() = GlobalContext.get().get()

    private fun call(phase: CallPhase, id: Int = 1, video: Boolean = false, canMerge: Boolean = false) = CallInfo(
        id = id, phase = phase, name = "Joëlle Martin", number = "+33698765432",
        connectedAt = if (phase == CallPhase.ACTIVE) FIXED_NOW - 60_000L else 0L,
        isConference = false, canHold = true, canMute = true, canMerge = canMerge, canSwap = false,
        endedReason = null, sims = emptyList(), video = video
    )

    private val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))

    // CallWindowBehaviourTest's Frame, at [fontScale].
    @Composable
    private fun Frame(fontScale: Float = 1f, body: @Composable () -> Unit) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalInspectionMode provides true, LocalDensity provides Density(density.density, fontScale)) {
            DialerTheme(darkTheme = false, dynamicColor = false) {
                val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                CompositionLocalProvider(
                    LocalGlass provides look,
                    LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    LocalLeftHanded provides false
                ) {
                    Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) { body() }
                }
            }
        }
    }

    // ---- Point 106: Answer, Decline and End & answer act in the tap, once.

    private var answers = 0
    private var declines = 0
    private var endAndAnswers = 0

    private fun incoming(endAndAnswer: Boolean = false) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            Frame {
                IncomingChoice(
                    onAnswer = { answers++ },
                    onDecline = { declines++ },
                    onWave = {},
                    onEndAndAnswer = if (endAndAnswer) { { endAndAnswers++ } } else null
                )
            }
        }
        compose.waitForIdle()
        // The clock held from here: what a tap does happens in the tap, before any frame.
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun answerActsInTheTapOnce() {
        incoming()
        compose.onAllNodesWithContentDescription("Answer").onFirst().performClick()
        assertEquals(1, answers)
        compose.onAllNodesWithContentDescription("Answer").onFirst().performClick()
        assertEquals(1, answers)
        assertEquals(0, declines)
        compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithContentDescription("Decline").onFirst().assertIsNotEnabled()
    }

    @Test
    fun declineActsInTheTapOnce() {
        incoming()
        compose.onAllNodesWithContentDescription("Decline").onFirst().performClick()
        assertEquals(1, declines)
        compose.onAllNodesWithContentDescription("Decline").onFirst().performClick()
        assertEquals(1, declines)
        assertEquals(0, answers)
    }

    @Test
    fun endAndAnswerActsInTheTapOnce() {
        incoming(endAndAnswer = true)
        compose.onAllNodesWithContentDescription("End & answer").onFirst().performClick()
        assertEquals(1, endAndAnswers)
        compose.onAllNodesWithContentDescription("End & answer").onFirst().performClick()
        assertEquals(1, endAndAnswers)
        assertEquals(0, answers)
        // Its buttons leave as Answer's do: Decline goes with its melt, no longer a target.
        compose.mainClock.advanceTimeByFrame()
        compose.onAllNodesWithContentDescription("Decline").onFirst().assertIsNotEnabled()
    }

    // ---- Point 107: the whole button takes the tap; its label never changes.

    private val muted = mutableListOf<Boolean>()

    private fun inCall(state: CallsState, fontScale: Float = 1f, keypad: () -> Boolean = { false }, presenter: DialpadPresenter? = null) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                this@CallActionsBehaviourTest.muted += muted
            }
            override fun applyRoute(route: AudioRoute) = Unit
        }
        compose.activity.setContent {
            Frame(fontScale) {
                if (presenter != null) {
                    CallScreen(state = state, keypadOpen = keypad(), onKeypad = {}, onAddCall = {}, actions = store, dialpadPresenter = presenter)
                } else {
                    CallScreen(state = state, keypadOpen = keypad(), onKeypad = {}, onAddCall = {}, actions = store)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun active(isMuted: Boolean = false, canMerge: Boolean = false) =
        CallsState(calls = listOf(call(CallPhase.ACTIVE, canMerge = canMerge)), muted = isMuted, route = routes.first(), routes = routes)

    @Test
    fun aTapOnTheLabelTogglesMute() {
        inCall(active())
        val label = compose.onAllNodesWithText("Mute", useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        compose.onRoot().performTouchInput { click(label.center) }
        compose.waitForIdle()
        assertEquals(listOf(true), muted)
    }

    @Test
    fun theLabelReadsMuteInBothStates() {
        inCall(active(isMuted = false))
        compose.onAllNodesWithText("Mute", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText("Unmute", useUnmergedTree = true).assertCountEquals(0)
        inCall(active(isMuted = true))
        compose.onAllNodesWithText("Mute", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText("Unmute", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun theDescriptionSaysTheState() {
        inCall(active(isMuted = false))
        compose.onAllNodesWithContentDescription("Unmuted").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Muted").assertCountEquals(0)
        inCall(active(isMuted = true))
        compose.onAllNodesWithContentDescription("Muted").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Unmuted").assertCountEquals(0)
    }

    @Test
    fun theSixCellsKeepOneHeightAtDoubleFont() {
        inCall(active(canMerge = true), fontScale = 2f)
        val cells = listOf("Unmuted", "Keypad", "Speaker, is Off", "Add call", "Hold call", "Merge", "More")
            .flatMap { compose.onAllNodesWithContentDescription(it).fetchSemanticsNodes() }
        assertEquals(6, cells.size)
        val heights = cells.map { it.boundsInRoot.height }.distinct()
        assertEquals("one height: $heights", 1, heights.size)
    }

    // ---- Point 108: the keypad keeps its tones across Hide.

    private fun digits(view: View): DigitsEditText? {
        if (view is DigitsEditText) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) digits(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @Test
    fun hideAndKeypadKeepTheDigits() {
        var keypad by mutableStateOf(true)
        val presenter = DialpadPresenter(store)
        inCall(active(), keypad = { keypad }, presenter = presenter)
        presenter.ui!!.appendDigitsToField('1')
        presenter.ui!!.appendDigitsToField('2')
        compose.waitForIdle()
        assertEquals("12", digits(compose.activity.window.decorView)!!.text.toString())
        keypad = false
        compose.waitForIdle()
        assertEquals(null, digits(compose.activity.window.decorView))
        keypad = true
        compose.waitForIdle()
        assertEquals("12", digits(compose.activity.window.decorView)!!.text.toString())
    }

    @Test
    fun aNewCallStartsEmpty() {
        var shown by mutableStateOf(active())
        val presenter = DialpadPresenter(store)
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            Frame { CallScreen(state = shown, keypadOpen = true, onKeypad = {}, onAddCall = {}, actions = store, dialpadPresenter = presenter) }
        }
        compose.waitForIdle()
        presenter.ui!!.appendDigitsToField('1')
        presenter.ui!!.appendDigitsToField('2')
        compose.waitForIdle()
        assertEquals("12", digits(compose.activity.window.decorView)!!.text.toString())
        shown = CallsState(calls = listOf(call(CallPhase.ACTIVE, id = 2)), route = routes.first(), routes = routes)
        compose.waitForIdle()
        assertEquals("", digits(compose.activity.window.decorView)!!.text.toString())
    }

    // ---- Point 110: a video call's notice, and "On hold" only for a held call behind.

    private fun notice(video: Boolean): Notification =
        CallNotifier(compose.activity.application).build(CallsState(calls = listOf(call(CallPhase.RINGING, video = video))), screenShown = false)!!

    @Test
    fun aVideoCallsNoticeIsVideo() {
        assertTrue(notice(video = true).extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO))
        assertFalse(notice(video = false).extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO))
    }

    @Test
    fun noOnHoldOverACallStillLive() {
        inCall(CallsState(calls = listOf(call(CallPhase.ACTIVE, id = 1), call(CallPhase.RINGING, id = 2)), route = routes.first(), routes = routes))
        compose.onAllNodesWithText("On hold", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun onHoldForAHeldCallBehind() {
        inCall(CallsState(calls = listOf(call(CallPhase.ACTIVE, id = 1), call(CallPhase.HOLDING, id = 2)), route = routes.first(), routes = routes))
        compose.onAllNodesWithText("On hold", useUnmergedTree = true).assertCountEquals(1)
    }
}
