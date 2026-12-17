package com.yaz.dialer.screenshot

import android.Manifest
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.call.networkOnNumberLine
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Requests.md point 112: the call's network on the number line beside the country, else on the status line beside the
 * timer, proved on its nodes, drawn on the app's own CallScreen in DialpadBehaviourTest's frame (the theme, look and
 * ground), the SIM put on 4G as CallScreenshotTest's set-up puts it: "4G" on France's line, after it (before it right
 * to left); on the timer's line for a hidden number (no country, no number on the number line); none on an encrypted
 * or ended call; the name still when the network goes; the rule itself (networkOnNumberLine) asked directly.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#firstFrame
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
 * not ported: twoG's picture and its 2G (platform: the lines' nodes are asserted here)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CallNetworkLineTest : ScreenshotBase() {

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

    private fun call(
        phase: CallPhase,
        name: String? = NAME,
        number: String = NUMBER,
        encrypted: Boolean = false,
        numberPresentation: Int = TelecomManager.PRESENTATION_ALLOWED
    ) = CallInfo(
        id = 1, phase = phase, name = name, number = number,
        connectedAt = if (phase == CallPhase.ACTIVE) FIXED_NOW - 60_000L else 0L,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList(), encrypted = encrypted, numberPresentation = numberPresentation
    )

    // A hidden number as CallStore names it (numberOf: PRESENTATION_RESTRICTED reads "Private number", no name): the
    // name line says it, the number line has no country and no number (BottomRow's label null).
    private fun hidden() = call(CallPhase.ACTIVE, name = null, number = HIDDEN, numberPresentation = TelecomManager.PRESENTATION_RESTRICTED)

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

    // The country is worked out off the main thread (rememberPlace): waited for.
    private fun waitForCountry() {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(COUNTRY, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun bounds(text: String): Rect =
        compose.onAllNodesWithText(text, useUnmergedTree = true)[0].fetchSemanticsNode().boundsInRoot

    @Test
    fun fourGBesideTheCountry() {
        firstFrame(call(CallPhase.ACTIVE))
        waitForCountry()
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val mark = bounds(G4)
        val country = bounds(COUNTRY)
        assertEquals("on France's line", country.center.y, mark.center.y, 1f)
        assertTrue("after France", mark.left >= country.right)
    }

    @Test
    fun fourGBeforeTheCountryRightToLeft() {
        firstFrame(call(CallPhase.ACTIVE), LayoutDirection.Rtl)
        waitForCountry()
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val mark = bounds(G4)
        val country = bounds(COUNTRY)
        assertEquals("on France's line", country.center.y, mark.center.y, 1f)
        assertTrue("before France", mark.right <= country.left)
    }

    @Test
    fun fourGBesideTheTimerWithoutCountry() {
        firstFrame(hidden())
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val mark = bounds(G4)
        // The timer "1:00", each character on its wheel (RollingText): its colon is a node of its own.
        val timer = bounds(":")
        assertEquals("on the timer's line", timer.center.y, mark.center.y, 1f)
        assertTrue("after the timer", mark.left >= timer.right)
        assertTrue("under the name", mark.top >= bounds(HIDDEN).bottom)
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

    // The network let go on the same screen: the mark leaves, the name does not move.
    @Test
    fun nameStillWithoutNetwork() {
        firstFrame(call(CallPhase.ACTIVE))
        waitForCountry()
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(1)
        val withNetwork = bounds(NAME).top
        CellWatch.forced.value = null
        compose.waitForIdle()
        compose.onAllNodesWithText(G4, useUnmergedTree = true).assertCountEquals(0)
        assertEquals(withNetwork, bounds(NAME).top, 0.5f)
    }

    // The rule both lines read: the number line while it shows a label or a mark, else the status line.
    @Test
    fun oneLineDecides() {
        assertTrue(networkOnNumberLine(COUNTRY, isWorkIconVisible = false, isHdIconVisible = false, isForwardIconVisible = false))
        assertTrue(networkOnNumberLine(null, isWorkIconVisible = false, isHdIconVisible = true, isForwardIconVisible = false))
        assertFalse(networkOnNumberLine(null, isWorkIconVisible = false, isHdIconVisible = false, isForwardIconVisible = false))
    }

    private companion object {
        const val NAME = "Joëlle Martin"
        const val NUMBER = "+33698765432"
        const val COUNTRY = "France"
        const val HIDDEN = "Private number"
        const val G4 = "4G"
    }
}
