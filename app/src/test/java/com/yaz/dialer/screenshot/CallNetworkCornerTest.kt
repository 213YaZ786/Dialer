package com.yaz.dialer.screenshot

import android.Manifest
import android.telephony.SubscriptionManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.After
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
import org.robolectric.shadows.ShadowSubscriptionManager

/**
 * Requests.md point 111: the call's network at the top end corner of the call screen, proved on its nodes, drawn on the
 * app's own CallScreen in DialpadBehaviourTest's frame (the theme, look and ground, the status bar's bottom read), the
 * SIM put on 4G as CallScreenshotTest's set-up puts it: the mark at the end margin under the status bar, above the
 * name, at the start margin right to left, none on an encrypted or ended call, the name still when the network goes.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#firstFrame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
 * not ported: twoG's picture and its 2G (platform: the corner's nodes are asserted here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CallNetworkCornerTest : ScreenshotBase() {

    // One SIM (Robolectric's ShadowSubscriptionManager) on 4G, as the debug build's DebugNetworkReceiver puts it.
    @Before
    fun oneSim() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        CellWatch.forced.value = Protocol.LTE
    }

    @After
    fun oneSimLetGo() {
        CellWatch.forced.value = null
    }

    // The status bar's bottom as the frame reads it, in px.
    private var statusBarBottom = -1

    private fun call(phase: CallPhase, encrypted: Boolean = false) = CallInfo(
        id = 1, phase = phase, name = NAME, number = NUMBER,
        connectedAt = if (phase == CallPhase.ACTIVE) FIXED_NOW - 60_000L else 0L,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList(), encrypted = encrypted
    )

    // firstFrame's frame around the call screen over [shown], in [direction].
    private fun firstFrame(shown: CallInfo, direction: LayoutDirection = LayoutDirection.Ltr) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))
        val state = CallsState(calls = listOf(shown), route = routes.first(), routes = routes)
        val actions: CallStore = GlobalContext.get().get()
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalLayoutDirection provides direction) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    statusBarBottom = WindowInsets.statusBars.getTop(LocalDensity.current)
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides false
                    ) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            CallScreen(state = state, keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = actions)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(text: String): Rect =
        compose.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot

    private val margin: Float get() = with(compose.density) { 24.dp.toPx() }

    @Test
    fun fourGAtTheEndCorner() {
        firstFrame(call(CallPhase.ACTIVE))
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val mark = bounds(G4)
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        assertTrue("right ${mark.right} within the end margin of $width", mark.right <= width - margin + 1f && mark.right >= width - margin - 1f)
        assertTrue("above the name", mark.bottom <= bounds(NAME).top)
        assertTrue("under the status bar", mark.top >= statusBarBottom)
    }

    @Test
    fun fourGAtTheStartRightToLeft() {
        firstFrame(call(CallPhase.ACTIVE), LayoutDirection.Rtl)
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val mark = bounds(G4)
        assertTrue("left ${mark.left} at the start margin", mark.left >= margin - 1f && mark.left <= margin + 1f)
        assertTrue("above the name", mark.bottom <= bounds(NAME).top)
    }

    @Test
    fun noMarkOnAnEncryptedCall() {
        firstFrame(call(CallPhase.ACTIVE, encrypted = true))
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun noMarkOnAnEndedCall() {
        firstFrame(call(CallPhase.ENDED))
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(0)
    }

    // The network let go on the same screen: the mark leaves, its room stays, the name does not move.
    @Test
    fun roomKeptWithoutNetwork() {
        firstFrame(call(CallPhase.ACTIVE))
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val withNetwork = bounds(NAME).top
        CellWatch.forced.value = null
        compose.waitForIdle()
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(0)
        assertEquals(withNetwork, bounds(NAME).top, 0.5f)
    }

    private companion object {
        const val NAME = "Ada Lovelace"
        const val NUMBER = "+33 6 12 34 56 78"
        const val G4 = "4G"
    }
}
