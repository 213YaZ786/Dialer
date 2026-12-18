package com.yaz.dialer.screenshot

import android.Manifest
import android.app.role.RoleManager
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.navigation.TopDestination
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The places point 169 touches, drawn under the phone's own SPEC_2026 schemes (PhoneSchemes: CMF, a light wallpaper
 * by night, a dark one by day) for the owner: the tabs with the round dialpad button, Settings with a filled button
 * (the screening warning's), Recents' filter menu with its chosen row, the call's buttons with one on, the in-call
 * keypad. Phone size only, named scheme2026_*; the pictures of the app's own palette stay as they are.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class Scheme2026ScreenshotTest : ScreenshotBase() {

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsScreenshotTest.kt#allowAndSeen
    @Before
    fun allowAndSeen() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
    }

    private val schemes: List<Triple<String, ColorScheme, Boolean>>
        get() = listOf(
            Triple("light_seed_night", Scheme2026LightSeedNight, true),
            Triple("dark_seed_day", Scheme2026DarkSeedDay, false)
        )

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#frames
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // Each scheme in turn, the phone only; with [monochrome], the monochrome style by night too.
    private fun both(name: String, window: Boolean = false, held: Boolean = true, monochrome: Boolean = false, interact: () -> Unit = {}, body: @Composable () -> Unit) {
        val all = if (monochrome) schemes + Triple("monochrome_night", SchemeMonochromeNight, true) else schemes
        all.forEach { (scheme, colors, night) ->
            captureScheme("scheme2026_${name}_$scheme", colors, night, interact = interact, window = window, held = held, body = body)
        }
    }

    // The tabs on Recents, as TabsScreenshotTest's tabs draws them: the guide and the button's show seen.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsScreenshotTest.kt#tabs
    // not ported: ContactsStandIn, edge, plain (point 169)
    private fun tabs(name: String, window: Boolean = false, monochrome: Boolean = false, interact: () -> Unit = {}) {
        val calls = Calls.log(compose.activity.packageName)
        val contacts = Calls.people
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        both(name, window = window, monochrome = monochrome, interact = { frames(); interact() }) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
    }

    @Test
    fun tabsDialpadButton() = tabs("tabs", monochrome = true)

    // The filter pill opened: its rows in a window of their own. Outgoing picked first, so the pill, named by its
    // choice, opens the menu with that row in the selected container (MenusAndSearchTest's morePillOpensGlassMenu).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#openFilterMenu
    // not ported: pickFilter (in app/src/test/java/com/yaz/dialer/screenshot/Scheme2026ScreenshotTest.kt#recentsFilterMenu)
    private fun openFilterMenu(label: String) {
        compose.onAllNodes(
            hasContentDescription(label) and SemanticsMatcher("collapsed") {
                it.config.getOrNull(SemanticsProperties.StateDescription) == "Collapsed"
            }
        ).onFirst().performClick()
        frames()
    }

    @Test
    fun recentsFilterMenu() = tabs("filter_menu", window = true) {
        openFilterMenu("More")
        compose.onAllNodes(hasText("Outgoing") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .onFirst().performClick()
        frames()
        openFilterMenu("Outgoing")
    }

    // Settings as it opens, with the caller ID and spam role available and not held, so its warning shows the filled
    // button (SetupZone's screeningMissing), as Robolectric's ShadowRoleManager makes a role available.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsScreenshotTest.kt#screen
    @Test
    fun settingsFilledButton() {
        shadowOf(compose.activity.getSystemService(RoleManager::class.java)).addAvailableRole(RoleManager.ROLE_CALL_SCREENING)
        both("settings", held = false, monochrome = true) {
            ReadableScroll { SettingsScreen(onBack = {}) }
        }
    }

    // An active call, Mute on, as CallScreenshotTest's call and calls build it; the keypad open for the second.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#screen
    // not ported: contacts, oneSim, edge (point 169)
    private fun call(name: String, keypad: Boolean, monochrome: Boolean = false) {
        val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))
        val state = CallsState(
            calls = listOf(
                CallInfo(
                    id = 1, phase = CallPhase.ACTIVE, name = null, number = "+33698765432",
                    connectedAt = FIXED_NOW - 247_000L, isConference = false, canHold = true, canMute = true,
                    canMerge = false, canSwap = false, endedReason = null, sims = emptyList()
                )
            ),
            muted = true,
            route = routes.first(),
            routes = routes
        )
        val actions: CallStore = GlobalContext.get().get()
        both(name, monochrome = monochrome, interact = {
            frames(1)
            offMainDone("The call's place")
            frames(29)
        }) {
            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = actions)
        }
    }

    @Test
    fun callButtonsOneOn() = call("call_buttons", keypad = false, monochrome = true)

    @Test
    fun callKeypad() = call("call_keypad", keypad = true)
}
