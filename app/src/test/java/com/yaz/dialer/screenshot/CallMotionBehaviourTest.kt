package com.yaz.dialer.screenshot

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.telephony.SubscriptionManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performSemanticsAction
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSubscriptionManager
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.feature.call.CallScreen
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
 * Requests.md points 148, 149, 153, 155, 167 and 171, the call screen's motion, proved on the app's own screen in
 * CallActionsBehaviourTest's frame and call: the end is still (the sheet, its disabled buttons and Hang up in place, no
 * wave, the window without its animation); a dialing call on the speaker draws nothing moving; the caller's name stands
 * at one place ringing, active and ended; an icon's turn ends upright and belongs to its button; the buttons' entrance
 * plays once per call; "On hold" is still text. Points 150, 151, 152 and 120: a video call's end, the keypad's entry,
 * the 2G notice and the call's menus leave through their own transitions. The clock is held and moved by hand where a
 * frame is asserted.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallActionsBehaviourTest.kt#CallActionsBehaviourTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class CallMotionBehaviourTest : ScreenshotBase() {

    private val store: CallStore get() = GlobalContext.get().get()

    private fun call(phase: CallPhase, id: Int = 1, canSwap: Boolean = false, canMerge: Boolean = false, video: Boolean = false) = CallInfo(
        id = id, phase = phase, name = "Joëlle Martin", number = "+33698765432",
        connectedAt = if (phase == CallPhase.ACTIVE || phase == CallPhase.HOLDING) FIXED_NOW - 60_000L else 0L,
        isConference = false, canHold = true, canMute = true, canMerge = canMerge, canSwap = canSwap,
        endedReason = null, sims = emptyList(), video = video
    )

    private val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))

    private fun calls(vararg calls: CallInfo) = CallsState(calls = calls.toList(), route = routes.first(), routes = routes)

    // CallActionsBehaviourTest's Frame, at [fontScale].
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

    // The call screen of [shown], the clock held from its first frame (a ringing call's hint never rests).
    // The keypad shown as [keypad] says; [onView] given the screen's view, whose haptics Robolectric's ShadowView records.
    private fun screen(shown: () -> CallsState, fontScale: Float = 1f, keypad: () -> Boolean = { false }, onView: (View) -> Unit = {}) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            Frame(fontScale) {
                onView(LocalView.current)
                CallScreen(state = shown(), keypadOpen = keypad(), onKeypad = {}, onAddCall = {}, actions = store)
            }
        }
        frames(60)
    }

    private fun frames(count: Int) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun image(description: String): Bitmap =
        compose.onAllNodesWithContentDescription(description).onFirst().captureToImage().asAndroidBitmap()

    // ---- Point 171: the model's still end. Once the call has ended the sheet stays where it was, its buttons drawn and
    // disabled (InCallFragment#setEnabled), End call in its place (shouldShowEndCallButton), no wave, no slide.

    // nameBounds' read, for a button by its content description.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#nameBounds
    private fun boundsOf(description: String): Rect =
        compose.onAllNodesWithContentDescription(description).onFirst().fetchSemanticsNode().boundsInRoot

    // The name and the buttons where they were, the grid disabled, Hang up shown, and the top pixel the old wave test
    // read (far from Hang up, a wave let go would reach it) unchanged.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#hangUpsWaveIsDrawnAfterAnAnswer
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#nameStandsStill
    private fun assertTheEndIsStill(name: Rect, hold: Rect, mute: Rect, hangUp: Rect, before: Bitmap) {
        assertEquals("the name moved", name, nameBounds())
        assertEquals("Hold moved", hold, boundsOf("Hold call"))
        assertEquals("Mute moved", mute, boundsOf("Unmuted"))
        assertEquals("Hang up moved", hangUp, boundsOf("Hang up"))
        compose.onAllNodesWithContentDescription("Hold call").onFirst().assertIsDisplayed().assertIsNotEnabled()
        compose.onAllNodesWithContentDescription("Unmuted").onFirst().assertIsDisplayed().assertIsNotEnabled()
        compose.onAllNodesWithContentDescription("Hang up").onFirst().assertIsDisplayed()
        val after = compose.onRoot().captureToImage().asAndroidBitmap()
        val x = before.width / 2
        val y = 4
        assertEquals("a wave was drawn", before.getPixel(x, y), after.getPixel(x, y))
    }

    // The old wave test's steps, its answer left out: a live call, Hang up tapped, Telecom's DISCONNECTED as CallStore
    // turns it into the ended call, then the next frame and 100 ms later.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#hangUpsWaveIsDrawnAfterAnAnswer
    @Test
    fun theSheetStaysStillWhenTheCallEnds() {
        var shown by mutableStateOf(calls(call(CallPhase.ACTIVE)))
        screen({ shown })
        frames(150)
        val name = nameBounds()
        val hold = boundsOf("Hold call")
        val mute = boundsOf("Unmuted")
        val hangUp = boundsOf("Hang up")
        val before = compose.onRoot().captureToImage().asAndroidBitmap()
        compose.onAllNodesWithContentDescription("Hang up").onFirst().performClick()
        shown = calls(call(CallPhase.ENDED))
        frames(1)
        assertTheEndIsStill(name, hold, mute, hangUp, before)
        compose.mainClock.advanceTimeBy(100L, ignoreFrameDuration = true)
        compose.waitForIdle()
        assertTheEndIsStill(name, hold, mute, hangUp, before)
    }

    // ---- Point 167: nothing moves around the speaker, nor around the face while the call goes out.

    // onHoldIsStill's two captures, of the whole screen of a dialing call with the speaker on, after the entrance.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallMotionBehaviourTest.kt#onHoldIsStill
    @Test
    fun aDialingCallWithTheSpeakerOnIsStill() {
        screen({ CallsState(calls = listOf(call(CallPhase.DIALING)), route = routes[1], routes = routes) })
        frames(150)
        val first = compose.onRoot().captureToImage().asAndroidBitmap()
        // The old arcs went round in 1.6 s: half of it, then a whole turn later.
        frames(48)
        val half = compose.onRoot().captureToImage().asAndroidBitmap()
        frames(96)
        val later = compose.onRoot().captureToImage().asAndroidBitmap()
        assertTrue("something moved while dialing on the speaker", first.sameAs(half))
        assertTrue("something moved while dialing on the speaker", first.sameAs(later))
    }

    // ---- Point 148: the caller's name stands at one place ringing, active and ended.

    private fun nameBounds(): Rect =
        compose.onAllNodesWithText("Joëlle Martin", useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot

    private fun nameStandsStill(fontScale: Float) {
        var shown by mutableStateOf(calls(call(CallPhase.RINGING)))
        screen({ shown }, fontScale)
        frames(60)
        val ringing = nameBounds()
        shown = calls(call(CallPhase.ACTIVE))
        frames(150)
        val active = nameBounds()
        shown = calls(call(CallPhase.ENDED))
        frames(150)
        val ended = nameBounds()
        assertEquals(ringing, active)
        assertEquals(active, ended)
    }

    @Test
    fun theNameStandsStillAcrossPhases() = nameStandsStill(1f)

    @Test
    fun theNameStandsStillAcrossPhasesAtDoubleFont() = nameStandsStill(2f)

    // ---- Point 149: an icon's turn ends upright; a button's state belongs to the button.

    @Test
    fun aTurnedIconComesToRestUpright() {
        screen({ calls(call(CallPhase.ACTIVE)) })
        frames(60)
        val before = image("Add call")
        compose.onAllNodesWithContentDescription("Add call").onFirst().performClick()
        frames(150)
        val after = image("Add call")
        assertTrue("the icon left turned", before.sameAs(after))
    }

    @Test
    fun aCellGivenAnotherButtonStartsAtRest() {
        // A second call held behind: Swap (SWITCH_TO_SECONDARY) in the second row's first cell.
        var twoCalls by mutableStateOf(true)
        screen({ if (twoCalls) calls(call(CallPhase.ACTIVE), call(CallPhase.HOLDING, id = 2)) else calls(call(CallPhase.ACTIVE)) })
        frames(60)
        compose.onAllNodesWithContentDescription("Swap").onFirst().performClick()
        // Mid-turn, the call behind leaves: Add call takes Swap's cell.
        frames(3)
        twoCalls = false
        frames(1)
        val first = image("Add call")
        frames(150)
        val rest = image("Add call")
        assertTrue("the new button took the old one's state", first.sameAs(rest))
    }

    // ---- Point 153: the buttons' entrance once per call.

    @Test
    fun theEntrancePlaysOncePerCall() {
        screen({ calls(call(CallPhase.ACTIVE)) })
        frames(60)
        val rest = image("Hold call")
        // The screen made a second time for the same call, as on a return from the island: Hold (the fifth button,
        // its rise the latest) already in place a few frames in.
        compose.activity.setContent {
            Frame { CallScreen(state = calls(call(CallPhase.ACTIVE)), keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store) }
        }
        frames(5)
        assertTrue("the entrance played again", rest.sameAs(image("Hold call")))
        // A new call plays it.
        compose.activity.setContent {
            Frame { CallScreen(state = calls(call(CallPhase.ACTIVE, id = 2)), keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store) }
        }
        frames(5)
        assertFalse("a new call's entrance did not play", rest.sameAs(image("Hold call")))
    }

    // ---- Point 155: "On hold" is still text.

    @Test
    fun onHoldIsStill() {
        screen({ calls(call(CallPhase.HOLDING)) })
        val first = compose.onAllNodesWithText("On hold", useUnmergedTree = true).onFirst().captureToImage().asAndroidBitmap()
        // Half of the old breath's 1100 ms later.
        frames(34)
        val later = compose.onAllNodesWithText("On hold", useUnmergedTree = true).onFirst().captureToImage().asAndroidBitmap()
        assertTrue("the status line moved", first.sameAs(later))
    }

    // ---- Point 150: a video call's end fades through to the voice layout.

    @Test
    fun aVideoCallsEndFadesThrough() {
        var shown by mutableStateOf(calls(call(CallPhase.ACTIVE, video = true)))
        screen({ shown })
        // The video layer's Hang up, alone: the voice layout is not drawn under it.
        compose.onAllNodesWithContentDescription("Hang up").assertCountEquals(1)
        shown = calls(call(CallPhase.ENDED, video = true))
        frames(3)
        // A few frames after the end the video layer is still there, fading out.
        compose.onAllNodesWithContentDescription("Hang up").assertCountEquals(1)
        frames(150)
        compose.onAllNodesWithContentDescription("Hang up").assertCountEquals(0)
        compose.onAllNodesWithText("Joëlle Martin", useUnmergedTree = true).assertCountEquals(1)
    }

    // ---- Point 151: the keypad's entry fades the caller's block as its exit does.

    @Test
    fun theKeypadsEntryFadesTheCallerThrough() {
        var keypad by mutableStateOf(false)
        screen({ calls(call(CallPhase.ACTIVE)) }, keypad = { keypad })
        val name = { compose.onAllNodesWithText("Joëlle Martin", useUnmergedTree = true) }
        name().assertCountEquals(1)
        keypad = true
        frames(3)
        // The large block still there, fading out, beside its compact line on its way in.
        name().assertCountEquals(2)
        frames(150)
        name().assertCountEquals(1)
        keypad = false
        frames(3)
        name().assertCountEquals(2)
        frames(150)
        name().assertCountEquals(1)
    }

    // ---- Point 152: the 2G notice, felt once per change, its own exit at the end.

    // The call's SIM on 2G, as CallScreenshotTest#twoG puts it there, let go after.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
    private fun onTwoG(body: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        CellWatch.forced.value = Protocol.G2
        try {
            body()
        } finally {
            CellWatch.forced.value = null
        }
    }

    @Test
    fun theTwoGNoticeIsFeltOnceAcrossTheKeypad() = onTwoG {
        var keypad by mutableStateOf(false)
        var view: View? = null
        screen({ calls(call(CallPhase.ACTIVE)) }, keypad = { keypad }, onView = { view = it })
        compose.onAllNodesWithText(TWO_G, useUnmergedTree = true).assertCountEquals(1)
        assertEquals(HapticFeedbackConstants.REJECT, shadowOf(view!!).lastHapticFeedbackPerformed())
        // A mark of our own after the notice's refusal: any haptic from here on replaces it.
        view!!.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        keypad = true
        frames(150)
        keypad = false
        frames(150)
        compose.onAllNodesWithText(TWO_G, useUnmergedTree = true).assertCountEquals(1)
        assertEquals("the notice was felt again", HapticFeedbackConstants.CLOCK_TICK, shadowOf(view!!).lastHapticFeedbackPerformed())
    }

    @Test
    fun theTwoGNoticeFadesAtTheEnd() = onTwoG {
        var shown by mutableStateOf(calls(call(CallPhase.ACTIVE)))
        screen({ shown })
        compose.onAllNodesWithText(TWO_G, useUnmergedTree = true).assertCountEquals(1)
        shown = calls(call(CallPhase.ENDED))
        frames(3)
        // Still there a few frames after the end, fading and closing its room.
        compose.onAllNodesWithText(TWO_G, useUnmergedTree = true).assertCountEquals(1)
        frames(150)
        compose.onAllNodesWithText(TWO_G, useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Point 120: the call's menus leave with Material's transition.

    // Material's own close action on the menu's scrim (GlassMenu's onClickLabel), acted on without a touch, which the
    // menu in the middle of the scrim would take.
    private val closeAction = SemanticsMatcher("closes the menu") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Close" }

    @Test
    fun aClosedMenuStaysUntilItsTransitionEnds() {
        // A conference line that swaps and merges: More takes the grid's last cell (CallScreenshotTest#more).
        screen({ calls(call(CallPhase.ACTIVE, canSwap = true, canMerge = true)) })
        compose.onAllNodesWithContentDescription("More").onFirst().performClick()
        frames(60)
        compose.onAllNodes(isPopup()).assertCountEquals(1)
        compose.onAllNodes(closeAction).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        frames(2)
        // Closed, yet still composed while the scale and the fade run.
        compose.onAllNodes(isPopup()).assertCountEquals(1)
        frames(60)
        compose.onAllNodes(isPopup()).assertCountEquals(0)
    }

    private companion object {
        const val TWO_G = "2G, this call can be listened to"
    }
}
