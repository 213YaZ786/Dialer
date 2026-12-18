package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.BlockedNumberContract
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.Participant
import com.yaz.dialer.core.call.SimChoice
import com.yaz.dialer.core.calllog.CallEntry
import com.yaz.dialer.core.calllog.CallKind
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixAction
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.feature.call.CallIsland
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.main.WelcomeContent
import com.yaz.dialer.feature.main.rememberSetupTiles
import com.yaz.dialer.feature.recents.NumberScreen
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.Readable
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import com.yaz.dialer.ui.component.LocalLeftHanded
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * Requests.md point 38: a picture of every interface and of what each button does, for the user's review. Each picture
 * is the real screen (CallScreen, CallIsland, MainTabs, DialpadScreen, NumberScreen, SettingsScreen, the guide's
 * WelcomeContent) after the real action, a tap, a long press or typed text, on the same fixed people and calls as the
 * other screenshot tests (Calls), at phone size by day only: `review_<area>_<what>_phone_light.png`.
 * The capture is Now in Android's captureMultiDevice and captureForDevice: for each device of the list (here the phone
 * alone) the qualifiers set from its spec, the content set again on the activity in inspection mode, then one picture,
 * pixel for pixel at half scale (DefaultRoborazziOptions). The picture is Roborazzi's captureScreenRoboImage, so a
 * menu's or a dialog's own window is in it.
 * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
 * not ported: captureMultiTheme, generateDescription (the review is by day, Dialer's own scheme), extractSpecs and
 * TestDeviceSpecs (the phone's qualifiers are written as ScreenshotBase's), DefaultTestDevices' foldable and tablet (phone
 * only, the brief), captureForDevice's checkRoboAccessibility (the roborazzi-accessibility-check library is not in the
 * shared catalogue, as ScreenshotBase says) and DeviceConfigurationOverride.DarkMode (DialerTheme takes darkTheme).
 * Kept out because the JVM cannot reach them: the update dialog (only in a release build, after GitHub answers) and
 * what Merge and Switch lead to (Telecom builds the conference and swaps the calls).
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class ReviewScreenshotTest : ScreenshotBase() {

    // Now in Android's DefaultTestDevices, the phone alone, in ScreenshotBase's qualifiers.
    private val devices = listOf("phone" to "w411dp-h914dp-420dpi")

    // The SIM's network callContacts puts on, let go after each test as CallScreenshotTest#twoG lets its 2G go.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
    @org.junit.After
    fun oneSimLetGo() {
        com.yaz.dialer.core.network.CellWatch.forced.value = null
    }

    // Now in Android's DefaultRoborazziOptions: pixel-perfect matching, the PNGs at half scale.
    private val defaultRoborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    /** One picture per device of [devices], named `review_<screenshotName>_<device>_light.png`. */
    private fun captureMultiDevice(
        screenshotName: String,
        held: Boolean = true,
        interact: () -> Unit = {},
        darkMode: Boolean = false,
        fontScale: Float = 1f,
        body: @Composable () -> Unit
    ) {
        devices.forEach { (deviceName, deviceSpec) ->
            captureForDevice(deviceName, deviceSpec, screenshotName, held, interact, darkMode = darkMode, fontScale = fontScale, body = body)
        }
    }

    /**
     * Now in Android's captureForDevice with its darkMode (here DialerTheme's darkTheme, the picture `_dark`), and two
     * of the app's own: [glass] off draws the stock Material You components (LocalGlass null, as the "Glass effects"
     * switch does), [fontScale] the system's font size.
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
     * not ported: DeviceConfigurationOverride, ForcedSize, extractSpecs (the qualifiers are set as a string)
     */
    private fun captureForDevice(
        deviceName: String,
        deviceSpec: String,
        screenshotName: String,
        held: Boolean,
        interact: () -> Unit,
        darkMode: Boolean = false,
        glass: Boolean = true,
        fontScale: Float = 1f,
        body: @Composable () -> Unit
    ) {
        // Set qualifiers from specs
        RuntimeEnvironment.setQualifiers(deviceSpec)
        val savedFontScale = RuntimeEnvironment.getFontScale()
        RuntimeEnvironment.setFontScale(fontScale)
        compose.mainClock.autoAdvance = !held
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                // MainActivity's DialerSurface: DialerTheme, the quiet glass look (none with glass off), the ground
                // (ScreenshotBase's Frame).
                DialerTheme(darkTheme = darkMode, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, glass, quiet = true, liquidZones = true)
                    // DialerSurface's LocalLeftHanded, read from the same store (ScreenshotBase's Frame).
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides settings.current.leftHanded
                    ) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            body()
                        }
                    }
                }
            }
        }
        try {
            settle(held)
            restless = false
            interact()
            if (restless) clockFrames() else settle(held)
            val darkModeDesc = if (darkMode) "dark" else "light"
            captureScreenRoboImage(
                "src/test/screenshots/review_${screenshotName}_${deviceName}_$darkModeDesc.png",
                roborazziOptions = defaultRoborazziOptions
            )
        } finally {
            RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    // A dialog holding a text field never rests (the main looper never idles while it is focused): after the tap that
    // opens it, the clock alone moves, never waiting for idle, as DialpadScreenshotTest's openNote draws the note.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#menuTravel
    private var restless = false

    private fun clockFrames() = repeat(30) { compose.mainClock.advanceTimeByFrame() }

    private fun openRestless(text: String) {
        compose.mainClock.autoAdvance = false
        texted(text).performClick()
        restless = true
        clockFrames()
    }

    private fun settle(held: Boolean) {
        if (held) frames() else compose.waitForIdle()
    }

    // A window of its own (a menu, a dialog) lays out between frames: with the clock held, frames one by one, as
    // CallScreenshotTest's frames().
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    // ---- What the tests tap ----

    private fun described(label: String): SemanticsNodeInteraction = compose.onAllNodesWithContentDescription(label).onFirst()

    private fun texted(text: String): SemanticsNodeInteraction = compose.onAllNodesWithText(text).onFirst()

    private fun tapDescribed(label: String) {
        described(label).performClick()
        frames()
    }

    private fun tapText(text: String) {
        texted(text).performClick()
        frames()
    }

    /** A key of GlassKeypad: a button known by its character, pressed by touch (its pointerInput, not a click action). */
    private fun key(char: Char): SemanticsNodeInteraction = compose.onAllNodes(
        hasContentDescription(char.toString()) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    ).onFirst()

    private fun pressKeys(keys: String) = keys.forEach { char ->
        key(char).performTouchInput { click() }
        compose.waitForIdle()
    }

    /** Held through its long press action named [label], as TabsScreenshotTest holds a card. */
    private fun longPressed(label: String, extra: SemanticsMatcher? = null): SemanticsNodeInteraction {
        val held = SemanticsMatcher("long press $label") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == label }
        return compose.onAllNodes(if (extra != null) held and extra else held).onFirst()
    }

    private fun clickLabel(label: String) =
        SemanticsMatcher("click $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    /**
     * Android's answer to the permissions the screen just asked, refused: the request Robolectric's ShadowActivity kept
     * (getLastRequestedPermission), answered through the activity's onRequestPermissionsResult, which hands it to the
     * activity result launcher that asked.
     */
    @Suppress("DEPRECATION")
    private fun refuseAsked() {
        val asked = shadowOf(compose.activity).lastRequestedPermission ?: return
        compose.activity.onRequestPermissionsResult(
            asked.requestCode,
            asked.requestedPermissions,
            IntArray(asked.requestedPermissions.size) { PackageManager.PERMISSION_DENIED }
        )
        frames()
    }

    // ---- 1. The call ----

    private val store: CallStore get() = GlobalContext.get().get()

    // The call screen's people, read through Android's contacts as CallScreenshotTest reads them; one SIM on 4G, as
    // CallScreenshotTest's set-up puts it, so every call picture shows its network at the top corner (a picture already
    // on a network of its own, onNetwork's, keeps it); let go after each test (oneSimLetGo).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
    private fun callContacts(contacts: Class<out ContentProvider> = CallScreenshotTest.TestContacts::class.java) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(android.telephony.SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        if (com.yaz.dialer.core.network.CellWatch.forced.value == null) {
            com.yaz.dialer.core.network.CellWatch.forced.value = com.yaz.dialer.core.network.Protocol.LTE
        }
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CAMERA)
        Robolectric.buildContentProvider(contacts).create(ContactsContract.AUTHORITY)
        val book: PhoneBook = GlobalContext.get().get()
        book.refresh()
        var tries = 0
        while (book.entries.value.isEmpty() && tries++ < 500) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private val earAndSpeaker = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))

    private fun call(
        id: Int,
        phase: CallPhase,
        name: String?,
        number: String,
        connectedAgo: Long? = null,
        canReplyByText: Boolean = false,
        canMerge: Boolean = false,
        video: Boolean = false,
        encrypted: Boolean = false,
        sims: List<SimChoice> = emptyList(),
        endedReason: String? = null
    ) = CallInfo(
        id = id, phase = phase, name = name, number = number,
        connectedAt = connectedAgo?.let { FIXED_NOW - it } ?: 0L,
        isConference = false, canHold = true, canMute = true, canMerge = canMerge, canSwap = false,
        endedReason = endedReason, sims = sims, canReplyByText = canReplyByText,
        replies = if (canReplyByText) listOf("Can't talk now. What's up?", "I'll call you right back.", "I'll call you later.") else emptyList(),
        video = video, encrypted = encrypted
    )

    /**
     * The call screen over [first], as CallActivity draws CallStore's state; the store's Controls, which the bound
     * InCallService sets, answer mute and route as Telecom answers them (CallKeysTest's), into the state shown.
     */
    private fun callScreen(
        name: String,
        first: CallsState,
        keypad: Boolean = false,
        canShowKeys: Boolean = false,
        darkMode: Boolean = false,
        fontScale: Float = 1f,
        tap: () -> Unit = {}
    ) {
        callContacts()
        var state by mutableStateOf(first)
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                state = state.copy(muted = muted)
            }

            override fun applyRoute(route: AudioRoute) {
                state = state.copy(route = route)
            }
        }
        captureMultiDevice(name, darkMode = darkMode, fontScale = fontScale, interact = {
            Thread.sleep(1000)
            frames()
            tap()
            frames()
        }) {
            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = store, canShowKeys = canShowKeys)
        }
    }

    // Requests.md point 70: an active call over the chat's encrypted line, our SMS there (the JVM has none: the screen is
    // told so): "End-to-end encrypted" a capsule that shows the keys, as CallScreenshotTest's active call.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#active
    @Test
    fun keysCall() = callScreen(
        "keys_call",
        one(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, encrypted = true)),
        canShowKeys = true
    )

    private fun one(call: CallInfo, routes: List<AudioRoute> = earAndSpeaker) = CallsState(calls = listOf(call), route = routes.first(), routes = routes)

    private val joelleActive get() = call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)

    @Test
    fun callMessage() = callScreen("call_message", one(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true))) {
        tapDescribed("Message")
    }

    @Test
    fun callSilence() = callScreen("call_silence", one(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true))) {
        tapDescribed("Silence")
    }

    @Test
    fun callWaiting() = callScreen(
        "call_waiting",
        CallsState(
            calls = listOf(call(2, CallPhase.RINGING, SOFIA, SOFIA_NUMBER, canReplyByText = true), call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)),
            route = earAndSpeaker.first(), routes = earAndSpeaker
        )
    )

    @Test
    fun callSimChooser() {
        val service = ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService")
        callScreen(
            "call_sim_chooser",
            one(
                call(
                    1, CallPhase.CHOOSE_SIM, JOELLE, JOELLE_NUMBER,
                    sims = listOf(SimChoice(PhoneAccountHandle(service, "1"), "Orange"), SimChoice(PhoneAccountHandle(service, "2"), "Free"))
                )
            )
        )
    }

    // Requests.md point 81: the chooser for a number of one contact, "Remember this choice" under the SIMs (the worker's
    // canSetDefault); by night ticked, at the 200 % font: the class's callSimChooser, captured through its
    // captureMultiDevice with Now in Android's darkMode and the app's fontScale.
    // https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    // not ported: captureMultiDevice (the class's own, above)
    private fun rememberChooser(): CallsState {
        val service = ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService")
        return one(
            call(
                1, CallPhase.CHOOSE_SIM, JOELLE, JOELLE_NUMBER,
                sims = listOf(SimChoice(PhoneAccountHandle(service, "1"), "Orange"), SimChoice(PhoneAccountHandle(service, "2"), "Free"))
            ).copy(canSetDefault = true)
        )
    }

    @Test
    fun callSimChooserRemember() = callScreen("call_sim_chooser_remember", rememberChooser())

    @Test
    fun callSimChooserRememberDark() = callScreen("call_sim_chooser_remember", rememberChooser(), darkMode = true) {
        tapText("Remember this choice")
    }

    @Test
    fun callSimChooserRememberFont200() = callScreen("call_sim_chooser_remember_font200", rememberChooser(), fontScale = 2f)

    // The call ends while shown (ending, below): it is never drawn ended from its first frame.
    @Test
    fun callEnded() = ending(
        joelleActive,
        call(1, CallPhase.ENDED, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, endedReason = "Busy"),
        listOf("ended" to null),
        prefix = "call"
    )

    @Test
    fun callMute() = callScreen("call_mute", one(joelleActive)) { tapDescribed("Unmuted") }

    private val everyRoute = earAndSpeaker + listOf(AudioRoute(AudioRoute.Kind.BLUETOOTH, "Pixel Buds Pro"), AudioRoute(AudioRoute.Kind.WIRED, "Wired headset"))

    @Test
    fun callRoutes() = callScreen("call_routes", one(joelleActive, everyRoute)) { tapDescribed("Handset earpiece, is on") }

    @Test
    fun callSpeaker() = callScreen("call_speaker", one(joelleActive)) { tapDescribed("Speaker, is Off") }

    @Test
    fun callConference() = callScreen(
        "call_conference",
        one(
            call(1, CallPhase.ACTIVE, null, "Conference", connectedAgo = MINUTES).copy(
                isConference = true,
                participants = listOf(
                    Participant(11, JOELLE, canSplit = true, canHangUp = true),
                    Participant(12, SOFIA, canSplit = true, canHangUp = true),
                    Participant(13, KENJI, canSplit = true, canHangUp = true)
                )
            )
        )
    )

    // The keypad's tones go to Telecom's call: one is made as CallKeysTest makes it (an InCallAdapter over a stand-in
    // IInCallAdapter, Robolectric's CallDetailsBuilder), given to the store, so DialpadPresenter's processDtmf appends
    // each key pressed to the keypad's line.
    private fun telecomCall() {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                "toString" -> "IInCallAdapter"
                else -> null
            }
        }
        val adapter = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder).apply { isAccessible = true }.newInstance(telecom)
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(Call.STATE_ACTIVE)
            .setHandle(Uri.fromParts("tel", JOELLE_NUMBER, null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", adapter, compose.activity.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        store.add(call)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun callKeypadTyped() {
        telecomCall()
        callScreen("call_keypad_typed", one(joelleActive), keypad = true) { pressKeys("1234#") }
    }

    // ---- The call screen as LineageOS's (points 39, 40, 41, 43, 46): `review_new_<state>` ----

    /**
     * The new call screen over [first], as callScreen draws it, through captureForDevice with its dark mode, glass
     * and font scale, on the phone or on [deviceSpec] (a small phone: under 580 dp high, the grid's small sizes).
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
     */
    private fun newCall(
        name: String,
        first: CallsState,
        keypad: Boolean = false,
        darkMode: Boolean = false,
        glass: Boolean = true,
        fontScale: Float = 1f,
        deviceSpec: String = devices.first().second,
        prefix: String = "new",
        contacts: Class<out ContentProvider> = CallScreenshotTest.TestContacts::class.java,
        tap: () -> Unit = {}
    ) {
        callContacts(contacts)
        var state by mutableStateOf(first)
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                state = state.copy(muted = muted)
            }

            override fun applyRoute(route: AudioRoute) {
                state = state.copy(route = route)
            }
        }
        val interact = {
            Thread.sleep(1000)
            frames()
            tap()
            frames()
        }
        captureForDevice(devices.first().first, deviceSpec, "${prefix}_$name", true, interact, darkMode, glass, fontScale) {
            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = store)
        }
    }

    // ---- The contact grid's states in Fossify's order, the user's choice (2026-12-13): `review_top_a_<state>` ----

    /**
     * One state of the contact grid, as Now in Android's captureMultiDevice takes a screen on a device of its list: the
     * device spec (the small phone), the font scale, the name, then the picture.
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
     */
    private fun top(screenshotName: String, first: CallsState, fontScale: Float = 1f, deviceSpec: String = devices.first().second) =
        newCall(screenshotName, first, fontScale = fontScale, deviceSpec = deviceSpec, prefix = "top_a")

    private val joelleSim2 get() = joelleRinging.copy(connectionLabel = "Free", work = true, forwarded = true)
    private val longRinging get() = call(1, CallPhase.RINGING, LONGEST, Calls.LONG_NUMBER, canReplyByText = true)
    private val arabicActive get() = call(1, CallPhase.ACTIVE, ARABIC, Calls.ARABIC_NUMBER, connectedAgo = MINUTES)
    private val strangerRinging get() = call(1, CallPhase.RINGING, null, STRANGER, canReplyByText = true)
    private val joelleHeld get() = call(1, CallPhase.HOLDING, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)

    // Each test calls top() (captureMultiDevice's steps, above) for one state.
    @Test fun topAIncoming() = top("incoming", one(joelleRinging))
    @Test fun topAIncomingNumber() = top("incoming_number", one(strangerRinging))
    @Test fun topAIncomingSim2() = top("incoming_sim2_work_forwarded", one(joelleSim2))
    @Test fun topAActive() = top("active", one(joelleActive))
    @Test fun topAOnHold() = top("on_hold", one(joelleHeld))
    @Test fun topALongName() = top("long_name", one(longRinging))
    @Test fun topAArabic() = top("arabic_name", one(arabicActive))
    @Test fun topAFont200() = top("font200", one(joelleSim2), fontScale = 2f)
    @Test fun topASmallScreen() = top("small_screen", one(joelleSim2), deviceSpec = "w360dp-h560dp-xhdpi")

    private val joelleRinging get() = call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true)

    @Test
    fun newIncoming() = newCall("incoming", one(joelleRinging))

    @Test
    fun newIncomingNumber() = newCall("incoming_number", one(call(1, CallPhase.RINGING, null, STRANGER, canReplyByText = true)))

    // Ringing on the second SIM (TopRow's "Incoming via", the SIM's name in the primary colour), a work call forwarded
    // to this phone (BottomRow's work and forward icons).
    @Test
    fun newIncomingSim2() = newCall(
        "incoming_sim2_work_forwarded",
        one(joelleRinging.copy(connectionLabel = "Free", work = true, forwarded = true))
    )

    @Test
    fun newDialing() = newCall("dialing", one(call(1, CallPhase.DIALING, SOFIA, SOFIA_NUMBER).copy(outgoing = true)))

    @Test
    fun newActive() = newCall("active", one(joelleActive))

    @Test
    fun newActiveMutedSpeaker() = newCall(
        "active_muted_speaker",
        one(joelleActive).copy(muted = true, route = earAndSpeaker.last())
    )

    @Test
    fun newOnHold() = newCall("on_hold", one(call(1, CallPhase.HOLDING, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)))

    @Test
    fun newKeypad() = newCall("keypad", one(joelleActive), keypad = true)

    // Pasted into the keypad's field through Android's own Paste (TextView's onTextContextMenuItem, as the text toolbar
    // calls it): its digits go out as tones one after the other, the line under the field saying how far.
    @Test
    fun newKeypadPasted() {
        telecomCall()
        newCall("keypad_pasted", one(joelleActive), keypad = true) {
            val clipboard = compose.activity.getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("code", "1234,5678#"))
            val field = digitsField(compose.activity.window.decorView)!!
            field.onTextContextMenuItem(android.R.id.paste)
            // Three tones in: 150 ms each, 200 ms apart.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900))
            frames()
        }
    }

    private fun digitsField(view: android.view.View): com.yaz.dialer.feature.dialpad.DigitsEditText? {
        if (view is com.yaz.dialer.feature.dialpad.DigitsEditText) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) digitsField(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    // A second call held behind: the on hold banner at the top, Swap and Merge in the grid.
    @Test
    fun newTwoCalls() = newCall(
        "two_calls",
        CallsState(
            calls = listOf(
                call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, canMerge = true),
                call(2, CallPhase.HOLDING, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES)
            ),
            route = earAndSpeaker.first(), routes = earAndSpeaker
        )
    )

    @Test
    fun newConference() = newCall(
        "conference",
        one(
            call(1, CallPhase.ACTIVE, null, "Conference", connectedAgo = MINUTES).copy(
                isConference = true,
                participants = listOf(
                    Participant(11, JOELLE, canSplit = true, canHangUp = true),
                    Participant(12, SOFIA, canSplit = true, canHangUp = true),
                    Participant(13, KENJI, canSplit = true, canHangUp = true)
                )
            )
        )
    )

    // A window under 580 dp high: the grid's small sizes (48 dp buttons in 76 dp cells).
    @Test
    fun newSmallScreen() = newCall("small_screen", one(joelleActive), deviceSpec = "w360dp-h560dp-xhdpi")

    @Test
    fun newFont200() = newCall("font200", one(joelleActive), fontScale = 2f)

    @Test
    fun newNight() = newCall("active", one(joelleActive), darkMode = true)

    // Glass effects off: the stock Material You components.
    @Test
    fun newActivePlain() = newCall("active_plain", one(joelleActive), glass = false)

    @Test
    fun newIncomingPlain() = newCall("incoming_plain", one(joelleRinging), glass = false)

    @Test
    fun newKeypadPlain() = newCall("keypad_plain", one(joelleActive), keypad = true, glass = false)

    @Test
    fun newNightPlain() = newCall("active_plain", one(joelleActive), darkMode = true, glass = false)

    // ---- The call's bottom panel as a glass pane over the recorded ground (point 55): `review_glasspanel_<state>` ----

    /**
     * One state of the call screen for the panel's glass, as Now in Android's captureMultiDevice takes a screen: the
     * device, the dark mode, the glass switch, the contacts behind it, the name, then the picture (newCall's steps).
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
     */
    private fun glassPanel(
        name: String,
        first: CallsState,
        keypad: Boolean = false,
        darkMode: Boolean = false,
        glass: Boolean = true,
        contacts: Class<out ContentProvider> = CallScreenshotTest.TestContacts::class.java
    ) = newCall(name, first, keypad = keypad, darkMode = darkMode, glass = glass, prefix = "glasspanel", contacts = contacts)

    private val strangerActive get() = call(1, CallPhase.ACTIVE, null, STRANGER, connectedAgo = MINUTES)

    // Each test calls glassPanel() (captureMultiDevice's steps, above) for one state.
    @Test fun glassPanelUnknown() = glassPanel("active_unknown", one(strangerActive))
    @Test fun glassPanelUnknownNight() = glassPanel("active_unknown", one(strangerActive), darkMode = true)
    // A saved contact with a photo and no poster chosen: the photo blurred behind the screen (CallingCard).
    @Test fun glassPanelPhoto() = glassPanel("active_photo", one(call(1, CallPhase.ACTIVE, POSTER, POSTER_NUMBER, connectedAgo = MINUTES)), contacts = PhotoContacts::class.java)
    // A saved contact with no photo: their colour (ContactGround).
    @Test fun glassPanelSaved() = glassPanel("active_saved", one(joelleActive))
    // A poster chosen in Contacts: the poster full screen.
    @Test fun glassPanelPoster() = glassPanel("active_poster", one(call(1, CallPhase.ACTIVE, POSTER, POSTER_NUMBER, connectedAgo = MINUTES)))
    @Test fun glassPanelIncoming() = glassPanel("incoming_unknown", one(strangerRinging))
    @Test fun glassPanelKeypad() = glassPanel("keypad_unknown", one(strangerActive), keypad = true)
    @Test fun glassPanelTwoCalls() = glassPanel(
        "two_calls",
        CallsState(
            calls = listOf(
                call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, canMerge = true),
                call(2, CallPhase.HOLDING, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES)
            ),
            route = earAndSpeaker.first(), routes = earAndSpeaker
        )
    )
    @Test fun glassPanelPlain() = glassPanel("active_unknown_plain", one(strangerActive), glass = false)

    /**
     * CallScreenshotTest's TestContacts with no look row: the poster's person keeps her photo but has chosen no poster,
     * so the call screen draws her photo blurred (CallingCard) instead of the poster. Its query, openAssetFile, getType,
     * insert, delete and update, the look rows ("data") answered empty, the rest by TestContacts itself.
     * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#TestContacts
     */
    class PhotoContacts : ContentProvider() {
        private val contacts = CallScreenshotTest.TestContacts()
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
            if (uri.pathSegments == listOf("data")) android.database.MatrixCursor(projection ?: arrayOf(ContactsContract.Data.CONTACT_ID))
            else contacts.query(uri, projection, selection, selectionArgs, sortOrder)
        override fun openAssetFile(uri: Uri, mode: String) = contacts.openAssetFile(uri, mode)
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    @Test
    fun callVideoCameraOff() = callScreen("call_video_camera_off", one(call(1, CallPhase.ACTIVE, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES, video = true))) {
        tapDescribed("Controls")
        tapDescribed("Camera off")
    }

    // The island inside the app, at the top of the page as the tabs' header holds it (ReturnToCallPill's call).
    private fun island(name: String, first: CallsState, opened: Boolean, tap: () -> Unit = {}) {
        var state by mutableStateOf(first)
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                state = state.copy(muted = muted)
            }

            override fun applyRoute(route: AudioRoute) {
                state = state.copy(route = route)
            }
        }
        captureMultiDevice(name, interact = tap) {
            var open by remember { mutableStateOf(opened) }
            Box(Modifier.fillMaxSize().padding(top = 48.dp), contentAlignment = Alignment.TopCenter) {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    CallIsland(state, state.primary!!, null, store, onOpenScreen = {}, room = maxWidth, opened = open, onOpened = { open = it })
                }
            }
        }
    }

    @Test
    fun islandRinging() = island("call_island_ringing", one(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER)), opened = false)

    @Test
    fun islandOpenMuted() = island("call_island_open_mute", one(joelleActive), opened = true) { tapDescribed("Mute") }

    // ---- 2. The tabs ----

    private val log get() = Calls.log(compose.activity.packageName)

    // A favourite with two numbers, whose tap asks which one.
    private val twoNumbers = listOf("+33711223344", "+33144556677").map { number ->
        PhoneEntry(contactId = 20, name = "Lina Haddad", number = number, digits = T9.clean(number), photo = null, starred = true)
    }

    private fun allowTabs() = shadowOf(compose.activity.application).grantPermissions(
        Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
    )

    // The one who may block: BlockedNumberContract's canCurrentUserBlockNumbers answered yes, no number blocked yet.
    private fun blockable() {
        Robolectric.buildContentProvider(TestBlockable::class.java).create(BlockedNumberContract.AUTHORITY)
    }

    private fun tabs(
        name: String,
        tab: TopDestination,
        calls: List<CallEntry> = log,
        contacts: List<PhoneEntry> = Calls.people,
        allowed: Boolean = true,
        hintSeen: Boolean = true,
        tap: () -> Unit = {}
    ) {
        if (allowed) allowTabs()
        // A phone's messaging and contacts apps, so the menus list the rows they answer (point 127).
        standInApps(compose.activity)
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = hintSeen, lastTab = tab.ordinal) }
        if (tab == TopDestination.CONTACTS) ContactsStandIn.serve(contacts)
        captureMultiDevice(name, interact = {
            if (tab == TopDestination.CONTACTS) {
                compose.waitUntil(10_000) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.onAllNodes(clickLabel("Open")).fetchSemanticsNodes().isNotEmpty()
                }
                frames(5)
            }
            tap()
            frames()
        }) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = calls, contacts = contacts)
        }
    }

    @Test
    fun favoriteMenu() = tabs("tabs_favorite_menu", TopDestination.FAVORITES) {
        longPressed("More", clickLabel("Call") and hasText("Valentina Ivanova")).performSemanticsAction(SemanticsActions.OnLongClick)
    }

    @Test
    fun frequentMenu() = tabs("tabs_frequent_menu", TopDestination.FAVORITES) {
        longPressed("More", clickLabel("Call") and SemanticsMatcher("a count of calls") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { Regex("\\d+ calls?").matches(it.text) }
        }).performSemanticsAction(SemanticsActions.OnLongClick)
    }

    // Requests.md points 82 and 128: the frequents' heading's Clear asks first, as ClearFrequentsDialog.onCreateDialog.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/ClearFrequentsDialog.java#onCreateDialog
    @Test
    fun frequentsClear() = tabs("tabs_frequents_clear", TopDestination.FAVORITES) {
        tapText("Clear")
    }

    @Test
    fun contactMenu() = tabs("tabs_contact_menu", TopDestination.CONTACTS) {
        longPressed("More", clickLabel("Open")).performSemanticsAction(SemanticsActions.OnLongClick)
    }

    @Test
    fun numberChooser() = tabs("tabs_number_chooser", TopDestination.FAVORITES, contacts = Calls.people + twoNumbers) {
        compose.onAllNodes(clickLabel("Call") and hasText("Lina Haddad")).onFirst().performClick()
    }

    // The search opened from its magnifier first (point 94: closed, the tabs show no field), then typed in.
    private fun search(text: String) {
        compose.onAllNodes(hasContentDescription("Search") and hasClickAction()).onFirst().performClick()
        frames()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput(text)
    }

    @Test
    fun searchFavorites() = tabs("tabs_search_favorites", TopDestination.FAVORITES) { search("jo") }

    @Test
    fun searchRecents() = tabs("tabs_search_recents", TopDestination.RECENTS) { search("jo") }

    @Test
    fun searchContacts() = tabs("tabs_search_contacts", TopDestination.CONTACTS) { search("jo") }

    @Test
    fun searchNoOne() = tabs("tabs_search_no_one", TopDestination.FAVORITES) { search("zzz") }

    @Test
    fun noMissedCalls() = tabs("tabs_no_missed", TopDestination.RECENTS, calls = log.filter { it.kind != CallKind.MISSED }) {
        compose.onNode(SemanticsMatcher("the Missed filter") {
            it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text } == listOf("Missed") &&
                it.config.getOrNull(SemanticsActions.OnClick) != null
        }).performClick()
    }

    // Recents' third filter pill (requests.md point 67, LineageOS's FilterSpinnerHelper): the kit's MenuPill, known by
    // its label and its collapsed state, then a type of its menu picked as a radio row.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/FilterSpinnerHelper.java#createTypeAdapter
    private fun openFilterMenu() {
        compose.onAllNodes(
            hasContentDescription("More") and SemanticsMatcher("collapsed") {
                it.config.getOrNull(SemanticsProperties.StateDescription) == "Collapsed"
            }
        ).onFirst().performClick()
        frames()
    }

    private fun pickFilter(label: String) {
        openFilterMenu()
        compose.onAllNodes(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .onFirst().performClick()
        frames()
    }

    @Test
    fun filterMoreMenu() = tabs("filter_more_menu", TopDestination.RECENTS) { openFilterMenu() }

    @Test
    fun filterOutgoing() = tabs("filter_outgoing", TopDestination.RECENTS) { pickFilter("Outgoing") }

    @Test
    fun filterEmpty() = tabs("filter_empty", TopDestination.RECENTS, calls = log.filter { it.kind != CallKind.BLOCKED }) {
        pickFilter("Blocked")
    }

    private fun recentsCardMenu() {
        longPressed("More", hasText("Incoming", substring = true)).performSemanticsAction(SemanticsActions.OnLongClick)
        frames()
    }

    @Test
    fun recentsUndo() = tabs("tabs_recents_undo", TopDestination.RECENTS) {
        recentsCardMenu()
        tapText("Delete from history")
    }

    // Requests.md point 77: after a short call the user hung up, the main screen's resume offers "Say why you called"
    // in the Undo bar's pane and place, over Recents, by day and by night. PostCall told as CallStore tells it (the hang
    // up pressed, an unanswered outgoing call just ended), the SIM ready.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/postcall/PostCall.java#promptUserForMessageIfNecessary
    @Test
    fun postCallPrompt() = postCall(darkMode = false)

    @Test
    fun postCallPromptNight() = postCall(darkMode = true)

    private fun postCall(darkMode: Boolean) {
        allowTabs()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.RECENTS.ordinal) }
        shadowOf(compose.activity.getSystemService(TelephonyManager::class.java)).setSimState(TelephonyManager.SIM_STATE_READY)
        com.yaz.dialer.core.call.PostCall.clear()
        com.yaz.dialer.core.call.PostCall.onDisconnectPressed()
        com.yaz.dialer.core.call.PostCall.onCallDisconnected("+33612345678", 0)
        val (deviceName, deviceSpec) = devices.first()
        captureForDevice(deviceName, deviceSpec, "postcall_prompt", held = true, interact = { frames() }, darkMode = darkMode) {
            MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = log, contacts = Calls.people)
        }
        com.yaz.dialer.core.call.PostCall.clear()
    }

    @Test
    fun recentsBlock() {
        blockable()
        tabs("tabs_recents_block", TopDestination.RECENTS) {
            recentsCardMenu()
            tapText("Block")
            // The row plays its wiggle before its action (PillMenu's PillRow), as selectTwo waits for Select's bounce.
            frames(120)
        }
    }

    // Several cards taken (requests.md point 72, SMS's selection): the card's menu offering Select, then a second card
    // taken by a tap, the pill at the top with the count, Select all and Delete; drawn as recentsBlock opens the card's
    // menu and taps an item of it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#recentsBlock
    // not ported: blockable (nothing is blocked here)
    @Test
    fun selectMenu() = tabs("select_menu", TopDestination.RECENTS) { recentsCardMenu() }

    @Test
    fun selectTwo() = tabs("select_two", TopDestination.RECENTS) {
        recentsCardMenu()
        // The row plays its bounce before its action (PillMenu's PillRow): the frames of the whole motion.
        tapText("Select")
        frames(120)
        compose.onAllNodes(clickLabel("Select")).onFirst().performClick()
        frames()
    }

    // The call log refused for good: Allow asks, Android answers no at once, the dialog says where to allow it.
    @Test
    fun permissionHelp() = tabs("tabs_permission_help", TopDestination.RECENTS, allowed = false) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CONTACTS)
        tapText("Allow")
        refuseAsked()
    }

    // The dialpad button's show, once after the guide: it starts 700 ms after the tabs.
    @Test
    fun dialpadHint() = tabs("tabs_dialpad_hint", TopDestination.FAVORITES, hintSeen = false) {
        compose.mainClock.advanceTimeBy(1500L)
    }

    // ---- 3. The dialpad ----

    private fun pad(name: String, typed: String, held: Boolean = false, entries: List<PhoneEntry> = Calls.people, tap: () -> Unit = {}) {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
        val calls = log
        captureMultiDevice(name, held = held, interact = tap) {
            DialpadScreen(initial = typed, onClose = {}, entries = entries, calls = calls)
        }
    }

    // Two SIMs, as DialpadScreenshotTest's twoSims: the second Telecom's default, both sending a note; [video] makes the
    // first take video calls too.
    private fun twoSims(video: Boolean = false, draw: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val telecom = compose.activity.getSystemService(TelecomManager::class.java)
        val handles = listOf("1" to "Orange", "2" to "Free").map { (id, label) ->
            val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
            val builder = PhoneAccount.builder(handle, label)
                .setCapabilities(
                    PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT or
                        (if (video && id == "1") PhoneAccount.CAPABILITY_VIDEO_CALLING else 0)
                )
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
                .setHighlightColor(if (id == "1") Color.rgb(255, 121, 0) else Color.rgb(205, 30, 37))
            PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
            telecom.registerPhoneAccount(builder.build())
            handle
        }
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, handles[1])
        try {
            draw()
        } finally {
            handles.forEach { telecom.unregisterPhoneAccount(it) }
            shadowOf(telecom).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
        }
    }

    private fun openMenu() = tapDescribed("More options")

    @Test
    // Point 95: Call via's accounts are the menu's second group; the other account picked there.
    fun dialpadCallVia() = twoSims { pad("dialpad_call_via", "0612345678") { openMenu(); tapText("Orange") } }

    @Test
    fun dialpadPause() = twoSims { pad("dialpad_pause", "0612345678") { openMenu(); tapText("Add 2-sec pause") } }

    @Test
    fun dialpadWait() = twoSims { pad("dialpad_wait", "0612345678") { openMenu(); tapText("Add wait") } }

    // Not pictured: the note dialog's History list. The dialog's field keeps the main looper busy, so no tap inside it
    // can be made on the JVM (Espresso's AppNotIdleException); DialpadScreenshotTest's note shows the dialog itself.

    // A number nobody has, typed key by key: the search's action rows under it, video included (a SIM takes it).
    @Test
    fun dialpadActions() = twoSims(video = true) { pad("dialpad_actions", "") { pressKeys("0699887766") } }

    // 2 held on an empty dialpad, no one given it yet: the speed dial's choice.
    @Test
    fun dialpadSpeedDial() = pad("dialpad_speed_dial", "") {
        key('2').performTouchInput { longClick() }
        compose.waitForIdle()
    }

    @Test
    fun dialpadPlus() = pad("dialpad_plus", "") {
        key('0').performTouchInput { longClick() }
        compose.waitForIdle()
    }

    // ---- 4. A number's page ----

    private fun page(name: String, number: String, everyCall: List<CallEntry>? = null, canShowKeys: Boolean = false, tap: () -> Unit = {}) {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG
        )
        val calls = everyCall ?: log
        captureMultiDevice(name, interact = tap) {
            NumberScreen(number = number, onBack = {}, onDial = {}, everyCall = calls, contacts = Calls.people, canShowKeys = canShowKeys)
        }
    }

    // Requests.md point 70: Joëlle's calls over the chat's encrypted line, our SMS there to show its keys (the JVM has
    // none: the page is told so): the Encrypted capsule in the header, as NumberScreenshotTest's sales page.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/NumberScreenshotTest.kt#sales
    @Test
    fun keysNumber() = page(
        "keys_number", JOELLE_NUMBER,
        everyCall = log.map { if (it.number == JOELLE_NUMBER) it.copy(encrypted = true) else it },
        canShowKeys = true
    )

    // The page scrolled to its history, as NumberScreenshotTest's toHistory.
    private fun toHistory() {
        compose.mainClock.autoAdvance = true
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Delete this history"))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun numberBlock() {
        blockable()
        page("number_block", Calls.LONG_NUMBER) { tapText("Block") }
    }

    @Test
    fun numberDelete() = page("number_delete", Calls.LONG_NUMBER) {
        toHistory()
        tapText("Delete this history")
    }

    @Test
    fun numberPrefix() = page("number_prefix", Calls.SALES_NUMBER) {
        // The dialog holds a text field: its window laid once the main looper has run, as settingsScreen's field (the
        // page's glow no longer keeps frames coming once it has faded in on the scheme's spec, point 172).
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#settingsScreen
        openRestless("Block numbers starting like this")
        repeat(30) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
        }
    }

    @Test
    fun numberHistoryMenu() = page("number_history_menu", Calls.LONG_NUMBER) {
        toHistory()
        longPressed("More", hasAnyDescendant(hasText("Incoming", substring = true)) or hasText("Incoming", substring = true))
            .performSemanticsAction(SemanticsActions.OnLongClick)
    }

    @Test
    fun numberSalesToggled() = page("number_sales_toggled", Calls.SALES_NUMBER) { tapText("Not a sales call") }

    // Requests.md point 68: a video call offered where the rule allows it (LineageOS's bindActionButtons). The SIMs of
    // twoSims, the first taking video calls; the calls over them (Calls.simLog), Valentina's a video call over the
    // second, Telecom's default: the same connection service, so hasPlacedCarrierVideoCall holds.
    @Test
    fun videoEntryRecentsMenu() = twoSims(video = true) {
        tabs("video_entry_recents_menu", TopDestination.RECENTS, calls = Calls.simLog()) {
            // Her Recents card (its tap opens the details), not her favourite's tile of the next page.
            longPressed("More", clickLabel("Details") and hasText("Valentina Ivanova", substring = true))
                .performSemanticsAction(SemanticsActions.OnLongClick)
            frames()
        }
    }

    @Test
    fun videoEntryNumber() = twoSims(video = true) { page("video_entry_number", "+79161234567", everyCall = Calls.simLog()) }

    // Requests.md point 69: a call's note. Ringing from a saved person with a subject, TopRow's label in place of the
    // incoming words (as callMessage draws a ringing call, no tap); and Recents' menu offering Call with a note, the
    // SIMs of twoSims both taking a call subject (as videoEntryRecentsMenu opens Valentina's card).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#callMessage
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#videoEntryRecentsMenu
    @Test
    fun subjectIncoming() = callScreen(
        "subject_incoming",
        one(
            call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true)
                .copy(callSubject = "Running late, start without me", isCallSubjectSupported = true)
        )
    )

    // A subject of about 400 characters, text from outside of any length: four lines, the face, name and panel in place.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#callMessage
    @Test
    fun subjectIncomingLong() = callScreen(
        "subject_incoming_long",
        one(
            call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true)
                .copy(callSubject = "Running late, start without me. ".repeat(13).trim(), isCallSubjectSupported = true)
        )
    )

    @Test
    fun subjectRecentsMenu() = twoSims {
        tabs("subject_recents_menu", TopDestination.RECENTS, calls = Calls.simLog()) {
            longPressed("More", clickLabel("Details") and hasText("Valentina Ivanova", substring = true))
                .performSemanticsAction(SemanticsActions.OnLongClick)
            frames()
        }
    }

    // ---- 5. Settings ----

    // Where sales call ranges are kept (France), as SettingsBothWaysTest sets the network's country.
    private fun inFrance() {
        shadowOf(compose.activity.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
    }

    // [field]: the last tap opens a dialog with a text field, which never rests: its window, which replaces the dialog
    // before it, is laid once the main looper has run, so thirty frames are run with the looper idled between them, as
    // ScreenshotBase's framesUntil runs them (never asking the nodes, which waits for an idle that never comes).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#framesUntil
    // not ported: framesUntil's present and its limit (no node is asked)
    private fun settingsScreen(name: String, section: String, vararg taps: String, field: Boolean = false) {
        inFrance()
        captureMultiDevice(name, held = false, interact = {
            tapText(section)
            taps.forEachIndexed { index, text -> if (field && index == taps.lastIndex) openRestless(text) else tapText(text) }
            if (field) repeat(30) {
                shadowOf(Looper.getMainLooper()).idle()
                compose.mainClock.advanceTimeByFrame()
            }
        }) {
            ReadableScroll { SettingsScreen(onBack = {}) }
        }
    }

    @Test
    fun settingsTheme() = settingsScreen("settings_theme", "Appearance", "Theme")

    @Test
    fun settingsTextSize() = settingsScreen("settings_text_size", "Appearance", "Text size")

    @Test
    fun settingsSortBy() = settingsScreen("settings_sort_by", "Appearance", "Sort by")

    @Test
    fun settingsNameFormat() = settingsScreen("settings_name_format", "Appearance", "Name format")

    @Test
    fun settingsAnnounce() = settingsScreen("settings_announce", "Calls", "Announce caller")

    @Test
    fun settingsUpdates() = settingsScreen("settings_updates", "About", "Updates")

    @Test
    fun settingsNotSales() {
        settings.update { it.copy(blockSalesCalls = true, salesAllowed = setOf(Calls.SALES_NUMBER, "+33162000001")) }
        settingsScreen("settings_not_sales", "Calls", "Not sales calls")
    }

    private fun prefixes() {
        val store: PrefixStore = GlobalContext.get().get()
        store.update {
            listOf(BlockedPrefix("+3316212", "01 62 12", PrefixAction.BLOCK), BlockedPrefix("+3328103", "02 81 03", PrefixAction.SILENCE))
        }
    }

    @Test
    fun settingsPrefixes() {
        prefixes()
        settingsScreen("settings_prefixes", "Calls", "Blocked prefixes")
    }

    @Test
    fun settingsAddPrefix() {
        prefixes()
        settingsScreen("settings_add_prefix", "Calls", "Blocked prefixes", "Add", field = true)
    }

    // Requests.md point 81: three contacts' SIMs remembered, the tile then shown, its dialog open: the class's
    // settingsPrefixes with the table filled, captured through captureMultiDevice.
    // https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
    // not ported: captureMultiDevice (the class's own, above)
    @Test
    fun settingsRememberedSims() {
        val store: com.yaz.dialer.data.settings.PreferredSimStore = GlobalContext.get().get()
        val service = ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService")
        listOf("11", "12", "13").forEach { store.update(it, PhoneAccountHandle(service, "1")) }
        settingsScreen("settings_remembered_sims", "Calls", "Remembered SIMs")
    }

    @Test
    fun settingsCallsAllOn() {
        settings.update {
            it.copy(silenceUnknown = true, blockSpoofed = true, blockHidden = true, blockSalesCalls = true, flipToSilence = true)
        }
        settingsScreen("settings_calls_all_on", "Calls")
    }

    // ---- 7. Lot 2 (points 42, 45, 49, 50, 52, 53, 54): `review_lot2_<state>` ----

    /**
     * One SIM put on [protocol] while [draw] runs, then let go: DialpadScreenshotTest's onNetwork as it is.
     * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadScreenshotTest.kt#onNetwork
     */
    private fun onNetwork(protocol: com.yaz.dialer.core.network.Protocol, draw: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(android.telephony.SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            org.robolectric.shadows.ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        com.yaz.dialer.core.network.CellWatch.forced.value = protocol
        try {
            draw()
        } finally {
            com.yaz.dialer.core.network.CellWatch.forced.value = null
        }
    }

    @Test
    fun lot2Call2g() = onNetwork(com.yaz.dialer.core.network.Protocol.G2) { callScreen("lot2_call_2g", one(joelleActive)) }

    @Test
    fun lot2Dialpad2g() = onNetwork(com.yaz.dialer.core.network.Protocol.G2) { pad("lot2_dialpad_2g", "") }

    // The log's missed calls not seen yet (Kenji's, the hidden one) beside the seen ones.
    @Test
    fun lot2RecentsUnseen() = tabs("lot2_recents_unseen", TopDestination.RECENTS)

    /**
     * A call that ends while the screen shows it, as captureForDevice draws a screen (the phone, by day, the app's
     * theme and quiet glass): [first] live, then, after [tap], Telecom's DISCONNECTED as CallStore turns it into the
     * ended call [ended]; each of [shots] a picture `review_lot2_<name>_phone_light.png` taken that many milliseconds
     * after the tap on the paused clock, null once everything has settled.
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
     * not ported: DeviceConfigurationOverride, ForcedSize, extractSpecs (the qualifiers are set as a string), darkMode (by day)
     */
    private fun ending(first: CallInfo, ended: CallInfo, shots: List<Pair<String, Long?>>, prefix: String = "lot2", tap: () -> Unit = {}) {
        callContacts()
        var state by mutableStateOf(one(first))
        val (deviceName, deviceSpec) = devices.first()
        RuntimeEnvironment.setQualifiers(deviceSpec)
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            CallScreen(state = state, keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store)
                        }
                    }
                }
            }
        }
        Thread.sleep(1000)
        frames()
        tap()
        state = one(ended)
        var at = 0L
        shots.forEach { (name, ms) ->
            if (ms == null) frames(120) else {
                if (ms > at) compose.mainClock.advanceTimeBy(ms - at, ignoreFrameDuration = true)
                at = ms
            }
            captureScreenRoboImage(
                "src/test/screenshots/review_${prefix}_${name}_${deviceName}_light.png",
                roborazziOptions = defaultRoborazziOptions
            )
        }
    }

    // Hang up tapped: frames of the end, the sheet still in its place with its buttons disabled (point 171), then the
    // ended call as it stays until the screen closes.
    @Test
    fun lot2HangUp() = ending(
        joelleActive,
        joelleActive.copy(phase = CallPhase.ENDED),
        listOf("hangup_0" to 0L, "hangup_100" to 100L, "hangup_200" to 200L, "hangup_400" to 400L, "hangup_settled" to null)
    ) { described("Hang up").performClick() }

    // The person called is busy: the call being placed ends with the network's reason.
    @Test
    fun lot2EndedBusy() = ending(
        call(1, CallPhase.DIALING, JOELLE, JOELLE_NUMBER).copy(outgoing = true),
        call(1, CallPhase.ENDED, JOELLE, JOELLE_NUMBER, endedReason = "Busy").copy(outgoing = true),
        listOf("ended_busy" to null)
    )

    // The other side hung up.
    @Test
    fun lot2EndedCallEnded() = ending(joelleActive, joelleActive.copy(phase = CallPhase.ENDED), listOf("ended_call_ended" to null))

    private val sofiaVideo get() = call(1, CallPhase.ACTIVE, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES, video = true)

    // Telecom's video state receiving nothing: their picture off.
    @Test
    fun lot2VideoTheirCameraOff() = callScreen(
        "lot2_video_their_camera_off",
        one(sofiaVideo.copy(videoState = android.telecom.VideoProfile.STATE_TX_ENABLED))
    )

    // One's own camera turned off from the controls, the controls closed again.
    @Test
    fun lot2VideoMyCameraOff() {
        store.camera(1, CallStore.Camera(on = false))
        callScreen("lot2_video_my_camera_off", one(sofiaVideo))
    }

    @Test
    fun lot2NumberHistoryMenu() = page("lot2_number_history_menu", Calls.LONG_NUMBER) {
        toHistory()
        longPressed("More", hasAnyDescendant(hasText("Incoming", substring = true)) or hasText("Incoming", substring = true))
            .performSemanticsAction(SemanticsActions.OnLongClick)
    }

    @Test
    fun lot2SettingsAppearance() = settingsScreen("lot2_settings_appearance", "Appearance")

    // "Material You call buttons" on: Answer and Hang up in the theme's primary and error roles.
    @Test
    fun lot2MaterialIncoming() {
        settings.update { it.copy(materialCallButtons = true) }
        newCall("material_incoming", one(joelleRinging), prefix = "lot2")
    }

    @Test
    fun lot2MaterialActive() {
        settings.update { it.copy(materialCallButtons = true) }
        newCall("material_active", one(joelleActive), prefix = "lot2")
    }

    // ---- 8. Left-handed (point 59): `review_left_<state>` ----

    /**
     * The call screen over [first] with Settings' Left-handed on, as newCall draws it through captureForDevice, by day
     * or by night. The work its page starts off the main thread is waited for with ScreenshotBase's offMainDone, not a
     * sleep, then [tap].
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
     */
    private fun leftCall(name: String, first: CallsState, darkMode: Boolean = false, tap: () -> Unit = {}) {
        settings.update { it.copy(leftHanded = true) }
        callContacts()
        var state by mutableStateOf(first)
        store.controls = object : CallStore.Controls {
            override fun applyMute(muted: Boolean) {
                state = state.copy(muted = muted)
            }

            override fun applyRoute(route: AudioRoute) {
                state = state.copy(route = route)
            }
        }
        val interact = {
            frames()
            offMainDone("the call screen")
            frames()
            tap()
            frames()
        }
        captureForDevice(devices.first().first, devices.first().second, "left_$name", true, interact, darkMode) {
            CallScreen(state = state, keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store)
        }
    }

    // Answer on the left, Decline on the right.
    @Test
    fun leftIncoming() = leftCall("incoming", one(joelleRinging))

    @Test
    fun leftIncomingNight() = leftCall("incoming", one(joelleRinging), darkMode = true)

    // Hang up and the controls, unfolded, at the bottom start.
    @Test
    fun leftVideo() = leftCall("video", one(sofiaVideo)) { tapDescribed("Controls") }

    // Each card's call button at its start, the hidden number's greyed one too.
    @Test
    fun leftRecents() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_recents", TopDestination.RECENTS)
    }

    // The dialpad button at its usual place mirrored, on the left.
    @Test
    fun leftTabsDialpadButton() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_tabs_dialpad_button", TopDestination.FAVORITES)
    }

    // Appearance opened, the Left-handed tile on.
    @Test
    fun leftSettingsAppearance() {
        settings.update { it.copy(leftHanded = true) }
        settingsScreen("left_settings_appearance", "Appearance")
    }

    // Requests.md point 83, lot A: every button of the right side on the left, every ordered row mirrored, each drawn
    // through the class's own helpers (captureMultiDevice, newCall, island, tabs, pad, settingsScreen) with the setting
    // on, as leftRecents draws Recents.
    // https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice

    // The guide's sixth tile, tapped: the setting on, the tile On at once.
    @Test
    fun leftGuide() {
        val roles = shadowOf(compose.activity.getSystemService(android.app.role.RoleManager::class.java))
        roles.addAvailableRole(android.app.role.RoleManager.ROLE_DIALER)
        roles.addAvailableRole(android.app.role.RoleManager.ROLE_CALL_SCREENING)
        captureMultiDevice("left_guide", interact = { tapText("Left-handed") }) {
            Readable { WelcomeContent(rememberSetupTiles(), reopened = false, onStart = {}) }
        }
        check(settings.current.leftHanded) { "the guide's tile did not turn Left-handed on" }
    }

    // The settings gear at the top's start.
    @Test
    fun leftTabs() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_tabs", TopDestination.FAVORITES)
    }

    // "546" spells "Lin": her mobile takes video calls, its camera before the face; Backspace, Call, then the empty
    // column; More options at the field's end. The phone book's rows as DialpadScreenshotTest's withPhoneBook serves them.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadScreenshotTest.kt#withPhoneBook
    // not ported: the photo (Lina's face stays the default one here)
    @Test
    fun leftDialpad() {
        settings.update { it.copy(leftHanded = true) }
        val lina = listOf("+33711223344", "+33144556677").map { number ->
            PhoneEntry(contactId = 20, name = "Lina Haddad", number = number, digits = T9.clean(number), photo = null, starred = false)
        }
        val book = Calls.people + lina
        ContactsStandIn.phones = book.map { entry ->
            when (entry.number) {
                "+33711223344" -> ContactsStandIn.StandInPhone(entry, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE, carrierPresence = ContactsContract.CommonDataKinds.Phone.CARRIER_PRESENCE_VT_CAPABLE)
                "+33144556677" -> ContactsStandIn.StandInPhone(entry, ContactsContract.CommonDataKinds.Phone.TYPE_WORK)
                else -> ContactsStandIn.StandInPhone(entry, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
            }
        }
        ContactsStandIn.serve(book)
        try {
            pad("left_dialpad", "546", entries = book) {
                compose.waitUntil(5_000) {
                    compose.onAllNodesWithText("Mobile", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                repeat(10) {
                    Thread.sleep(30)
                    compose.waitForIdle()
                }
            }
        } finally {
            ContactsStandIn.phones = emptyList()
            ContactsStandIn.people = emptyList()
        }
    }

    // The call's grid, each row's columns reversed: More at the bottom start.
    @Test
    fun leftCallGrid() {
        settings.update { it.copy(leftHanded = true) }
        newCall("call", one(joelleActive), prefix = "left")
    }

    // The call's keypad, Hide at the field's end.
    @Test
    fun leftCallKeypad() {
        settings.update { it.copy(leftHanded = true) }
        newCall("call_keypad", one(joelleActive), keypad = true, prefix = "left")
    }

    // Answer outermost at the start, then Decline, then the face and the words.
    @Test
    fun leftIslandRinging() {
        settings.update { it.copy(leftHanded = true) }
        island("left_island_ringing", one(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER)), opened = false)
    }

    // Hang up, Speaker, Mute.
    @Test
    fun leftIslandOpen() {
        settings.update { it.copy(leftHanded = true) }
        island("left_island_open", one(joelleActive), opened = true)
    }

    // The selection pill: Delete, Select all, the count, Leave; as selectTwo takes two cards.
    @Test
    fun leftSelection() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_selection", TopDestination.RECENTS) {
            recentsCardMenu()
            tapText("Select")
            frames(120)
            compose.onAllNodes(clickLabel("Select")).onFirst().performClick()
            frames()
        }
    }

    // The Undo bar: Undo before the words; as recentsUndo deletes a card.
    @Test
    fun leftUndo() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_undo", TopDestination.RECENTS) {
            recentsCardMenu()
            tapText("Delete from history")
        }
    }

    // The letters' rail at the list's start, its room kept there: enough people for the rail (ContactsScreen's
    // RAIL_FROM, 12), the fixed ones and six more.
    @Test
    fun leftContacts() {
        settings.update { it.copy(leftHanded = true) }
        val more = listOf("Chloé Dubois", "David Cohen", "Elena García", "Farid Benali", "Hana Suzuki", "Lucas Moreau")
            .mapIndexed { i, name ->
                val number = "+3361000000$i"
                PhoneEntry(contactId = 40L + i, name = name, number = number, digits = T9.clean(number), photo = null, starred = false)
            }
        tabs("left_contacts", TopDestination.CONTACTS, contacts = Calls.people + more)
    }

    // Remove before each prefix.
    @Test
    fun leftPrefixes() {
        settings.update { it.copy(leftHanded = true) }
        prefixes()
        settingsScreen("left_prefixes", "Calls", "Blocked prefixes")
    }

    // Requests.md point 85, lot B: the kit's components with the setting on. "Clear call history?" side by side, Clear
    // at the start, then Cancel (ZoneDialog's ZoneDialogButtons); opened as TabsScreenshotTest's recentsClear opens it,
    // every missed call seen, the list scrolled to its end.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/TabsScreenshotTest.kt#recentsClear
    @Test
    fun leftDialog() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_dialog", TopDestination.RECENTS, calls = log.map { it.copy(isNew = false) }) {
            compose.mainClock.autoAdvance = true
            compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    hasAnyDescendant(hasText("All")) and hasAnyDescendant(hasText("Missed"))
            ).performScrollToKey("clear")
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            compose.onAllNodesWithText("Clear call history").onFirst().performClick()
            frames()
        }
    }

    // The main search typed: its cross before the field, the search glyph at its end (SearchPill), as searchFavorites types.
    @Test
    fun leftSearch() {
        settings.update { it.copy(leftHanded = true) }
        tabs("left_search", TopDestination.FAVORITES) { search("jo") }
    }

    // ---- 9. Point 78: why a call failed, the Wi-Fi warnings: `review_<dialog>_phone_<light|dark>` ----

    /**
     * The call screen over [shown] with the dialog [open] puts in the store (CallStore's own functions, the screen
     * shown), drawn through captureForDevice by day or by night, at [fontScale].
     * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
     */
    private fun callDialog(name: String, shown: CallInfo, darkMode: Boolean = false, fontScale: Float = 1f, open: () -> Unit) {
        callContacts()
        store.screenShown(true)
        open()
        val interact = {
            Thread.sleep(1000)
            frames()
        }
        captureForDevice(devices.first().first, devices.first().second, name, true, interact, darkMode, fontScale = fontScale) {
            CallScreen(state = one(shown), keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store)
        }
    }

    // A Telecom call ended with [cause], made as telecomCall makes one, on a SIM's account.
    private fun disconnectedCall(cause: DisconnectCause): Call {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                "toString" -> "IInCallAdapter"
                else -> null
            }
        }
        val adapter = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder).apply { isAccessible = true }.newInstance(telecom)
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(Call.STATE_DISCONNECTED)
            .setHandle(Uri.fromParts("tel", JOELLE_NUMBER, null))
            .setAccountHandle(PhoneAccountHandle(ComponentName("com.android.phone", "TelephonyConnectionService"), "1"))
            .setDisconnectCause(cause)
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", adapter, compose.activity.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        return call
    }

    private val joelleEnded get() = call(1, CallPhase.ENDED, JOELLE, JOELLE_NUMBER).copy(outgoing = true)

    private fun disconnect(cause: DisconnectCause) = store.showDialogOrToastForDisconnectedCall(1, disconnectedCall(cause))

    private val wifiOff = DisconnectCause(DisconnectCause.ERROR, null, "Turn on Wi-Fi calling to call over Wi-Fi.", "REASON_WIFI_ON_BUT_WFC_OFF")
    private val barred = DisconnectCause(
        DisconnectCause.ERROR, null,
        "Calls to this destination are barred on your line. Contact your operator to lift the barring, or call from another line.",
        null
    )

    @Test
    fun disconnectWifiCalling() = callDialog("disconnect_wifi_calling", joelleEnded) { disconnect(wifiOff) }

    @Test
    fun disconnectError() = callDialog("disconnect_error", joelleEnded) { disconnect(barred) }

    @Test
    fun disconnectErrorNight() = callDialog("disconnect_error", joelleEnded, darkMode = true) { disconnect(barred) }

    @Test
    fun disconnectErrorFont200() = callDialog("disconnect_error_font200", joelleEnded, fontScale = 2f) { disconnect(barred) }

    @Test
    fun disconnectVideo() = callDialog("disconnect_video", joelleEnded) {
        disconnect(DisconnectCause(DisconnectCause.ERROR, null, null, DisconnectCause.REASON_IMS_ACCESS_BLOCKED))
    }

    // "Show warning every time" kept on before: the checkbox checked.
    @Test
    fun internationalWifi() = callDialog("international_wifi", call(1, CallPhase.DIALING, SOFIA, SOFIA_NUMBER).copy(outgoing = true, wifi = true)) {
        settings.update { it.copy(alwaysShowInternationalCallOnWifiWarning = true) }
        store.onInternationalCallOnWifi(1)
    }

    @Test
    fun handoverWifiFailed() = callDialog("handover_wifi_failed", sofiaVideo) { store.onHandoverToWifiFailed(1) }

    // ---- 6. The guide ----

    // Contacts asked from its tile and refused for good: the tile says Refused.
    @Test
    fun guideRefused() {
        val roles = shadowOf(compose.activity.getSystemService(android.app.role.RoleManager::class.java))
        roles.addAvailableRole(android.app.role.RoleManager.ROLE_DIALER)
        roles.addAvailableRole(android.app.role.RoleManager.ROLE_CALL_SCREENING)
        captureMultiDevice("guide_refused", interact = {
            tapText("Contacts")
            refuseAsked()
        }) {
            Readable { WelcomeContent(rememberSetupTiles(), reopened = false, onStart = {}) }
        }
    }

    /** The user may block numbers, and none is blocked yet. */
    class TestBlockable : ContentProvider() {
        override fun onCreate() = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle = Bundle().apply {
            putBoolean("can_block", true)
            putBoolean("blocked", false)
        }

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    private companion object {
        const val MINUTES = 4 * 60_000L + 7_000L
        const val JOELLE = "Joëlle Martin"
        const val JOELLE_NUMBER = "+33698765432"
        const val SOFIA = "Sofia Rossi"
        const val SOFIA_NUMBER = "+393331234567"
        const val STRANGER = "+33611223344"
        const val LONGEST = "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne"
        const val ARABIC = "يوسف بن علي"
        const val KENJI = "Kenji Watanabe"
        const val POSTER = "Valentina Ivanova"
        const val POSTER_NUMBER = "+79161234567"
    }
}
