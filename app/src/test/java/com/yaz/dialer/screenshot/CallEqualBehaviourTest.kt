package com.yaz.dialer.screenshot

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.Lifecycle
import com.yaz.dialer.MainActivity
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.SimChoice
import com.yaz.dialer.feature.call.CallActivity
import com.yaz.dialer.feature.call.CallIsland
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.call.IncomingChoice
import com.yaz.dialer.feature.call.elapsed
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy
import kotlin.math.abs

/**
 * Requests.md points 156 to 162, the call's equal things as LineageOS InCallUI has them (Apache-2.0), proved on the
 * app's own screens in CallActionsBehaviourTest's frame and on Telecom calls made as CallWindowBehaviourTest makes them:
 * the island's label (BottomRow#getLabelForPhoneNumber), one clock (ContactGridManager#updateBottomRow's Chronometer),
 * the ringing row at the grid's sizes (incall_labeled_button_size), Silence checked (CheckableLabeledButton#setChecked),
 * Answer and Decline mirrored (AnswerFragment#onCreateView), the SIM rows centred, and a fast double tap acting once
 * (InCallPresenter#addCallClicked).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallActionsBehaviourTest.kt#Frame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#inCallAdapter
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class CallEqualBehaviourTest : ScreenshotBase() {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val store: CallStore get() = GlobalContext.get().get()

    // What Telecom was asked for the calls: each IInCallAdapter method, by name.
    private val told = mutableListOf<String>()

    @Before
    fun overlaysAllowed() {
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
    }

    private val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))

    private fun info(
        phase: CallPhase,
        name: String? = "Joëlle Martin",
        number: String = "+33698765432",
        connectedAt: Long = if (phase == CallPhase.ACTIVE) FIXED_NOW - 60_000L else 0L,
        id: Int = 1,
        sims: List<SimChoice> = emptyList()
    ) = CallInfo(
        id = id, phase = phase, name = name, number = number, connectedAt = connectedAt,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = sims
    )

    // CallActionsBehaviourTest's Frame.
    @Composable
    private fun Frame(body: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInspectionMode provides true) {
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

    private fun show(qualifiers: String = "w411dp-h914dp-420dpi", body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        compose.activity.setContent { Frame(body) }
        compose.waitForIdle()
    }

    private fun island(call: CallInfo) = show {
        CallIsland(CallsState(calls = listOf(call), route = routes.first(), routes = routes), call, null, store, onOpenScreen = {}, room = 380.dp, opened = false, onOpened = {})
    }

    private fun texts(): List<String> = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }

    // ---- Point 156: the island's second line.

    @Test
    fun aContactWithNoPlaceShowsTheirNumber() {
        island(info(CallPhase.RINGING, name = "Joëlle Martin", number = "12345"))
        compose.onAllNodesWithText("12345", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText("Mobile", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aBareNumberWithNoPlaceHasNoSecondLine() {
        island(info(CallPhase.RINGING, name = null, number = "12345"))
        // The number once, as the name; under it nothing.
        compose.onAllNodesWithText("12345", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText("Mobile", useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Point 157: one clock.

    @Test
    fun anHourAndAQuarterReadsTheSameOnBoth() {
        var screen = ""
        show {
            screen = elapsed(FIXED_NOW - 4_503_000L)
            CallIsland(
                CallsState(calls = listOf(info(CallPhase.ACTIVE, connectedAt = FIXED_NOW - 4_503_000L)), route = routes.first(), routes = routes),
                info(CallPhase.ACTIVE, connectedAt = FIXED_NOW - 4_503_000L), null, store, onOpenScreen = {}, room = 380.dp, opened = false, onOpened = {}
            )
        }
        assertEquals("1:15:03", screen)
        compose.onAllNodesWithText("1:15:03", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun notConnectedTheIslandHasNoClock() {
        island(info(CallPhase.ACTIVE, connectedAt = 0L))
        val clocks = texts().filter { Regex("""\d+:\d\d""").containsMatchIn(it) }
        assertEquals(emptyList<String>(), clocks)
    }

    // ---- Point 158: the ringing row at the grid's sizes.

    private fun sizesOf(): Pair<Float, Float> {
        val view = compose.onAllNodesWithTag("iconView", useUnmergedTree = true).onFirst().fetchSemanticsNode().size
        val image = compose.onAllNodesWithTag("iconDrawable", useUnmergedTree = true).onFirst().fetchSemanticsNode().size
        assertEquals(view.width, view.height)
        return view.width.toFloat() to image.width.toFloat()
    }

    private fun ringingRowAndGrid(qualifiers: String) {
        show(qualifiers) { IncomingChoice(onAnswer = {}, onDecline = {}, onWave = {}, onMessage = {}) }
        val ringing = sizesOf()
        show(qualifiers) {
            CallScreen(
                state = CallsState(calls = listOf(info(CallPhase.ACTIVE)), route = routes.first(), routes = routes),
                keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store
            )
        }
        val grid = sizesOf()
        assertEquals(grid, ringing)
    }

    @Test
    fun theRingingRowTakesTheGridsSizes() = ringingRowAndGrid("w411dp-h914dp-420dpi")

    @Test
    fun theRingingRowTakesTheGridsSmallWindowSizes() = ringingRowAndGrid("w411dp-h560dp-420dpi")

    // ---- Point 159: Silence, one icon and one word, checked once tapped.

    @Test
    fun silenceIsCheckedOnceAndKeepsItsWord() {
        var silenced by mutableStateOf(false)
        var silences = 0
        show { IncomingChoice(onAnswer = {}, onDecline = {}, onWave = {}, onSilence = { silences++; silenced = true }, silenced = silenced) }
        compose.onAllNodesWithText("Silence", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodes(hasContentDescription("Silence") and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(1, silences)
        compose.onAllNodesWithText("Silence", useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodesWithText("Silenced", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Silenced").assertCountEquals(1)
        // At full strength, not dimmed as a control out of order.
        val label = compose.onAllNodesWithText("Silence", useUnmergedTree = true).onFirst().fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertEquals(1f, layouts.single().layoutInput.style.color.alpha)
        // No more taps.
        compose.onAllNodesWithContentDescription("Silenced").onFirst().performClick()
        compose.waitForIdle()
        assertEquals(1, silences)
    }

    // ---- Point 160: Answer and Decline mirrored.

    @Test
    fun holdAndAnswerStaysMirroredWithDecline() {
        show { IncomingChoice(onAnswer = {}, onDecline = {}, onWave = {}, onEndAndAnswer = {}) }
        val middle = compose.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        val answer = compose.onAllNodes(hasContentDescription("Hold & answer") and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.center.x
        val decline = compose.onAllNodes(hasContentDescription("Decline") and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("answer ${answer - middle}, decline ${middle - decline}", abs((answer - middle) - (middle - decline)) <= 1f)
    }

    // ---- Point 161: the SIM chooser's rows centred.

    private val handle = PhoneAccountHandle(ComponentName("com.android.phone", "TelephonyConnectionService"), "1")

    @Test
    fun aSimRowsTextsAreCentred() {
        val sims = listOf(SimChoice(handle, "SIM 1"), SimChoice(PhoneAccountHandle(handle.componentName, "2"), "SIM 2"))
        show {
            CallScreen(
                state = CallsState(calls = listOf(info(CallPhase.CHOOSE_SIM, sims = sims))),
                keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store
            )
        }
        val row = compose.onAllNodes(hasText("SIM 1") and hasClickAction()).onFirst().fetchSemanticsNode().boundsInRoot
        val text = compose.onAllNodesWithText("SIM 1", useUnmergedTree = true).onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("row ${row.center.x}, text ${text.center.x}", abs(row.center.x - text.center.x) <= 1f)
    }

    // ---- Point 162: a fast double tap acts once.

    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> return@newProxyInstance System.identityHashCode(proxy)
                "equals" -> return@newProxyInstance proxy === args?.get(0)
                "toString" -> return@newProxyInstance "IInCallAdapter"
                else -> told += method.name
            }
            null
        }
        val constructor = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder)
        constructor.isAccessible = true
        return constructor.newInstance(telecom)
    }

    /** A Telecom call in [state] given to the store, as Telecom gives it to the InCallService (CallWindowBehaviourTest's). */
    private fun call(state: Int, telecomId: String = "call1", number: String = "+33612345678"): Call {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(state)
            .setHandle(Uri.fromParts("tel", number, null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, telecomId, inCallAdapter(), app.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        store.add(call)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return call
    }

    private fun dialpadsStarted(): Int {
        var count = 0
        while (true) {
            val intent: Intent = shadowOf(app).nextStartedActivity ?: return count
            if (intent.component?.className == MainActivity::class.java.name && intent.action == Intent.ACTION_DIAL) count++
        }
    }

    @Test
    fun addCallTwiceInOneFrameStartsOneDialpad() {
        call(Call.STATE_ACTIVE)
        ActivityScenario.launch(CallActivity::class.java).use {
            compose.waitForIdle()
            dialpadsStarted()
            compose.mainClock.autoAdvance = false
            val addCall = compose.onAllNodes(hasContentDescription("Add call") and hasClickAction()).onFirst()
            addCall.performClick()
            addCall.performClick()
            assertEquals(1, dialpadsStarted())
        }
    }

    @Test
    fun addCallMutesUntilTheScreenShowsAgain() {
        val mutes = mutableListOf<Boolean>()
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                mutes += muted
            }
            override fun applyRoute(route: AudioRoute) = Unit
        }
        call(Call.STATE_ACTIVE)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            dialpadsStarted()
            compose.onAllNodes(hasContentDescription("Add call") and hasClickAction()).onFirst().performClick()
            compose.waitForIdle()
            assertEquals(listOf(true), mutes)
            // The dialer over the call screen, then the call screen shown again: the call's voice back, Add call free.
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertEquals(listOf(true, false), mutes)
            compose.onAllNodes(hasContentDescription("Add call") and hasClickAction()).onFirst().performClick()
            compose.waitForIdle()
            assertEquals(2, dialpadsStarted())
        }
    }

    @Test
    fun mergeTwiceInOneFrameMergesOnce() {
        call(Call.STATE_ACTIVE)
        val id = store.state.value.calls.single().id
        store.merge(id)
        store.merge(id)
        assertEquals(1, told.count { it == "mergeConference" || it == "conference" })
    }

    @Test
    fun swapTwiceInOneFrameSwapsOnce() {
        call(Call.STATE_ACTIVE, telecomId = "call1")
        val active = store.state.value.calls.single().id
        call(Call.STATE_HOLDING, telecomId = "call2", number = "+33698765432")
        store.swap(active)
        store.swap(active)
        assertEquals(1, told.count { it == "unholdCall" || it == "holdCall" || it == "swapConference" })
    }

    @Test
    fun aSimRowTwiceInOneFrameChoosesOnce() {
        call(Call.STATE_ACTIVE)
        val id = store.state.value.calls.single().id
        show {
            CallScreen(
                state = CallsState(calls = listOf(info(CallPhase.CHOOSE_SIM, id = id, sims = listOf(SimChoice(handle, "SIM 1"))))),
                keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store
            )
        }
        compose.mainClock.autoAdvance = false
        val row = compose.onAllNodes(hasText("SIM 1") and hasClickAction()).onFirst()
        row.performClick()
        row.performClick()
        assertEquals(1, told.count { it == "phoneAccountSelected" })
    }
}
