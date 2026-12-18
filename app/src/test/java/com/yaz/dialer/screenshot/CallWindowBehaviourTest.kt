package com.yaz.dialer.screenshot

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.net.Uri
import android.telecom.Call
import android.telecom.TelecomManager
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.feature.call.CallActivity
import com.yaz.dialer.feature.call.CallScreen
import com.yaz.dialer.feature.call.Replies
import com.yaz.dialer.feature.call.SMALL_PICTURE_TAG
import com.yaz.dialer.feature.call.VideoStage
import com.yaz.dialer.feature.call.getShouldShowVideoUi
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import com.yaz.dialer.di.appModule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * Requests.md points 104, 105 and 109: the call window as LineageOS InCallUI's InCallActivity, each behaviour proved on
 * its attribute. The manifest's windowSoftInputMode and screenOrientation read from the package manager (as AddCallTest
 * reads MainActivity's); the replies and the written reply on the app's own Replies; the requested orientation and
 * Back on the call screen's activity over a Telecom call made as CallKeysTest makes it; the window's flags read back as
 * CallScreenSecurityTest reads FLAG_SECURE, the show-when-locked and turn-screen-on calls from Robolectric's
 * ShadowActivity; the end of the activity through a shadow recording finishAndRemoveTask (Robolectric's own shadow
 * marks finish and finishAndRemoveTask alike, so the call itself is what is recorded).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/CallKeysTest.kt#CallKeysTest
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/CallScreenSecurityTest.kt#CallScreenSecurityTest
 * not ported: muteTurnsTheMicrophoneOffThenOn, theKeypadSendsTonesFromTheKeyboard, callAnswersARingingCallAsAudio,
 * theAnswerSensorReplacedIsCleanedUp, cameraIsConsumed, key (in app/src/test/java/com/yaz/dialer/feature/call/CallKeysTest.kt#CallKeysTest)
 * not ported: secure, hidesOverlays, setSecureScreen's test (in app/src/test/java/com/yaz/dialer/feature/call/CallScreenSecurityTest.kt#CallScreenSecurityTest)
 * not ported: startKoinOnce, stopKoinAgain (in app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#ScreenshotBase)
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36])
class CallWindowBehaviourTest : ScreenshotBase() {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val store: CallStore get() = GlobalContext.get().get()

    // What Telecom was asked for the call: each IInCallAdapter method, with its argument after the call's id.
    private val told = mutableListOf<Pair<String, Any?>>()

    @Before
    fun overlaysAllowed() {
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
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

    /** A Telecom call in [state] given to the store, as Telecom gives it to the InCallService, with [capabilities]. */
    private fun call(state: Int, direction: Int, capabilities: Int = 0): Call {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(direction)
            .setState(state)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        ReflectionHelpers.setField(details, "mCallCapabilities", capabilities)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), app.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        store.add(call)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return call
    }

    // The frame of the app's screens (MenusAndSearchTest's firstFrame): the theme, the look and the ground.
    @Composable
    private fun Frame(night: Boolean = false, body: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            DialerTheme(darkTheme = night, dynamicColor = false) {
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

    // ReviewScreenshotTest's settle, its held clock let run again first: after a tap or a typed text the screen settles
    // (a frame moved by hand recomposes nothing while the clock is held, so the dialog would never show nor leave).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ReviewScreenshotTest.kt#settle
    // not ported: held, frames (the clock is held only for the picture, after the dialog is up)
    private fun settle() {
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    // ---- Point 104: the window resizes for the keyboard; point 105: its orientation held.

    @Suppress("DEPRECATION")
    @Test
    fun windowResizesAndHoldsItsOrientation() {
        val info: ActivityInfo = app.packageManager.getActivityInfo(ComponentName(app, CallActivity::class.java), 0)
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR, info.screenOrientation)
    }

    // ---- Point 171: the window opens and closes without the system's transition, as Theme.InCallScreen's
    // windowAnimationStyle @null; the app's other windows keep the platform's (Theme.Dialer).
    // windowResizesAndHoldsItsOrientation's read of the manifest, then the activity's theme read as a Theme reads it.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#windowResizesAndHoldsItsOrientation
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/theme/res/values/styles.xml#Theme.InCallScreen
    @Test
    fun windowHasNoWindowAnimation() {
        val info: ActivityInfo = app.packageManager.getActivityInfo(ComponentName(app, CallActivity::class.java), 0)
        val theme = app.resources.newTheme().apply { applyStyle(info.theme, true) }
        val values = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowAnimationStyle))
        assertEquals(0, values.getResourceId(0, 0))
        values.recycle()
        val parent = app.resources.newTheme().apply { applyStyle(com.yaz.dialer.R.style.Theme_Dialer, true) }
        val parentValues = parent.obtainStyledAttributes(intArrayOf(android.R.attr.windowAnimationStyle))
        assertTrue(parentValues.getResourceId(0, 0) != 0)
        parentValues.recycle()
    }

    // ---- Point 104: "Write your own" a row, its dialog.

    private val sent = mutableListOf<String>()

    private val send = hasText("Send") and hasClickAction()

    private fun replies() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent { Frame { Replies(REPLIES, onSend = { sent += it }, onBack = {}) } }
        compose.waitForIdle()
    }

    private fun openWritten() {
        compose.onNodeWithText(WRITE).performClick()
        settle()
        // The clock held once the dialog is up, so its picture is the same at every run.
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun writtenReplyOpensFocused() {
        replies()
        compose.onAllNodes(isDialog()).assertCountEquals(0)
        openWritten()
        compose.onAllNodes(isDialog()).assertCountEquals(1)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(send).assertIsNotEnabled()
    }

    @Test
    fun blankKeepsSendDisabled() {
        replies()
        openWritten()
        compose.onNode(hasSetTextAction()).performTextInput("   ")
        settle()
        compose.onNode(send).assertIsNotEnabled()
    }

    @Test
    fun sendSendsTrimmedOnceAndCloses() {
        replies()
        openWritten()
        compose.onNode(hasSetTextAction()).performTextInput("  On my way  ")
        settle()
        compose.onNode(send).assertIsEnabled().performClick()
        settle()
        assertEquals(listOf("On my way"), sent)
        compose.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Test
    fun cancelClosesWithoutSending() {
        replies()
        openWritten()
        compose.onNode(hasSetTextAction()).performTextInput("On my way")
        settle()
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        settle()
        assertEquals(emptyList<String>(), sent)
        compose.onAllNodes(isDialog()).assertCountEquals(0)
    }

    @Test
    fun aReplyIsSentAtOnce() {
        replies()
        compose.onNodeWithText(REPLIES[1]).performClick()
        compose.waitForIdle()
        assertEquals(listOf(REPLIES[1]), sent)
        compose.onAllNodes(isDialog()).assertCountEquals(0)
    }

    // ---- Point 105: only a video call turns.

    @Test
    fun videoCallAsksTheFreeOrientation() {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val voice = store.state.value.calls.single()
                val onCallsChanged = CallActivity::class.java.getDeclaredMethod("onCallsChanged", CallsState::class.java)
                onCallsChanged.isAccessible = true
                onCallsChanged.invoke(activity, CallsState(calls = listOf(voice.copy(video = true))))
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, activity.requestedOrientation)
                onCallsChanged.invoke(activity, CallsState(calls = listOf(voice)))
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR, activity.requestedOrientation)
            }
        }
    }

    // InCallActivity#getShouldShowVideoUi on CallList's first call: a ringing video call turns too, an ended one before
    // a live voice call does not.
    @Test
    fun theFirstCallDecides() {
        assertTrue(getShouldShowVideoUi(CallsState(calls = listOf(info(CallPhase.RINGING, video = true)))))
        assertFalse(getShouldShowVideoUi(CallsState(calls = listOf(info(CallPhase.ACTIVE)))))
        assertFalse(getShouldShowVideoUi(CallsState(calls = listOf(info(CallPhase.ENDED, video = true), info(CallPhase.ACTIVE, id = 2)))))
        assertFalse(getShouldShowVideoUi(CallsState()))
    }

    private fun info(phase: CallPhase, video: Boolean = false, id: Int = 1) = CallInfo(
        id = id, phase = phase, name = "Joëlle Martin", number = "+33698765432", connectedAt = 0L,
        isConference = false, canHold = true, canMute = true, canMerge = false, canSwap = false,
        endedReason = null, sims = emptyList(), video = video
    )

    // ---- Point 105: the small picture stays inside the window when it shrinks.

    @Test
    fun smallPictureStaysInside() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        var side by mutableStateOf(DpSize(411.dp, 914.dp))
        val video = info(CallPhase.ACTIVE, video = true)
        compose.activity.setContent { Frame { Box(Modifier.size(side)) { VideoStage(video, store) } } }
        compose.waitForIdle()
        side = DpSize(300.dp, 300.dp)
        compose.waitForIdle()
        val limit = with(compose.density) { 300.dp.toPx() }
        val shown = compose.onNodeWithTag(SMALL_PICTURE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("left $shown", shown.left >= 0f)
        assertTrue("top $shown", shown.top >= 0f)
        assertTrue("right $shown past $limit", shown.right <= limit + 0.5f)
        assertTrue("bottom $shown past $limit", shown.bottom <= limit + 0.5f)
    }

    // ---- Point 109: Back while a call rings.

    @Suppress("DEPRECATION")
    @Test
    fun backWhileRingingKeepsTheScreen() {
        call(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            scenario.onActivity { it.onBackPressed() }
            compose.waitForIdle()
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun backClosesTheRepliesFirst() {
        call(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING, Call.Details.CAPABILITY_RESPOND_VIA_TEXT)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            compose.onAllNodesWithContentDescription("Message").onFirst().performClick()
            compose.waitForIdle()
            compose.onAllNodesWithText(WRITE).assertCountEquals(1)
            scenario.onActivity { it.onBackPressed() }
            compose.waitForIdle()
            compose.onAllNodesWithText(WRITE).assertCountEquals(0)
            scenario.onActivity { assertFalse(it.isFinishing) }
            // Back again with the answer buttons back: still ignored while the call rings.
            scenario.onActivity { it.onBackPressed() }
            compose.waitForIdle()
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }

    // ---- Point 154: Back folds only toward an island that is there.

    // An active call's screen opened as the island opens it ([fromIsland]) or as the notice does, Back pressed with the
    // clock held, then [check] one frame later; backWhileRingingKeepsTheScreen's way of pressing Back.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#backWhileRingingKeepsTheScreen
    @Suppress("DEPRECATION")
    private fun backFrom(fromIsland: Boolean, check: (ActivityScenario<CallActivity>) -> Unit) {
        call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        val intent = android.content.Intent(app, CallActivity::class.java)
        if (fromIsland) intent.putExtra(CallActivity.FROM_ISLAND, true)
        ActivityScenario.launch<CallActivity>(intent).use { scenario ->
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            scenario.onActivity { it.onBackPressed() }
            compose.mainClock.advanceTimeByFrame()
            check(scenario)
        }
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#backWhileRingingKeepsTheScreen
    @Test
    fun backFromTheIslandFolds() = backFrom(fromIsland = true) { scenario ->
        // The fold runs: the screen still there, closing once it reaches the island.
        scenario.onActivity { assertFalse(it.isFinishing) }
        repeat(120) { compose.mainClock.advanceTimeByFrame() }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        scenario.onActivity { assertTrue(it.isFinishing) }
    }

    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallWindowBehaviourTest.kt#backWhileRingingKeepsTheScreen
    @Test
    fun backFromTheNoticeClosesWithoutFolding() = backFrom(fromIsland = false) { scenario ->
        scenario.onActivity { assertTrue(it.isFinishing) }
    }

    // ---- Point 109: the window's flags by audio route.

    private fun window(route: AudioRoute.Kind, ringing: Boolean, check: (Activity) -> Unit) {
        if (ringing) call(Call.STATE_RINGING, Call.Details.DIRECTION_INCOMING)
        else call(Call.STATE_ACTIVE, Call.Details.DIRECTION_OUTGOING)
        val routes = listOf(AudioRoute(route, "Out"))
        store.setAudio(false, routes.first(), routes)
        ActivityScenario.launch(CallActivity::class.java).use { scenario ->
            compose.waitForIdle()
            scenario.onActivity(check)
        }
    }

    private fun cheekPressesIgnored(activity: Activity) =
        (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES) != 0

    @Test
    fun earpieceTurnsTheScreenOn() = window(AudioRoute.Kind.EARPIECE, ringing = false) { activity ->
        assertTrue(cheekPressesIgnored(activity))
        assertTrue(shadowOf(activity).showWhenLocked)
        assertTrue(shadowOf(activity).turnScreenOn)
    }

    @Test
    fun bluetoothWithoutRingingLeavesTheScreen() = window(AudioRoute.Kind.BLUETOOTH, ringing = false) { activity ->
        assertTrue(cheekPressesIgnored(activity))
        assertTrue(shadowOf(activity).showWhenLocked)
        assertFalse(shadowOf(activity).turnScreenOn)
    }

    @Test
    fun bluetoothWithRingingTurnsTheScreenOn() = window(AudioRoute.Kind.BLUETOOTH, ringing = true) { activity ->
        assertTrue(cheekPressesIgnored(activity))
        assertTrue(shadowOf(activity).turnScreenOn)
    }

    // ---- The written reply's picture, phone, light and dark (ReviewScreenshotTest's callMessage, the dialog opened).

    private val pictureOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    private fun writtenPicture(night: Boolean) {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))
        val ringing = info(CallPhase.RINGING).copy(canReplyByText = true, replies = REPLIES)
        val state = CallsState(calls = listOf(ringing), route = routes.first(), routes = routes)
        compose.activity.setContent {
            Frame(night) { CallScreen(state = state, keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = store) }
        }
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Message").onFirst().performClick()
        compose.waitForIdle()
        openWritten()
        captureScreenRoboImage(
            "src/test/screenshots/review_call_message_written_phone_${if (night) "dark" else "light"}.png",
            roborazziOptions = pictureOptions
        )
    }

    @Test
    fun writtenReplyLight() = writtenPicture(night = false)

    @Test
    fun writtenReplyDark() = writtenPicture(night = true)

    private companion object {
        const val WRITE = "Write your own"
        val REPLIES = listOf("Can't talk now. What's up?", "I'll call you right back.", "I'll call you later.")
    }
}

/**
 * Point 109: the call screen ends with its task, as InCallActivity#finish. The activity driven by Robolectric's
 * ActivityController on the app's Koin module, as CallScreenSecurityTest drives it (outside ScreenshotBase, whose
 * instrumented package keeps Robolectric's own shadow on the app's activities), shown and hidden; finish() read through
 * TaskShadowActivity below.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/CallScreenSecurityTest.kt#CallScreenSecurityTest
 * not ported: secure, hidesOverlays and the two tests on FLAG_SECURE (in app/src/test/java/com/yaz/dialer/feature/call/CallScreenSecurityTest.kt#CallScreenSecurityTest)
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36], shadows = [TaskShadowActivity::class])
class CallTaskTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(app)
            modules(appModule)
        }
        shadowOf(app).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
    }

    @org.junit.After
    fun stopKoinAgain() {
        org.koin.core.context.stopKoin()
        com.yaz.dialer.core.shortcuts.awaitShortcutWork()
    }

    @Test
    fun endingRemovesTheTaskShown() {
        val activity = org.robolectric.Robolectric.buildActivity(CallActivity::class.java).create().start().resume().visible().get()
        activity.finish()
        assertTrue(Shadow.extract<TaskShadowActivity>(activity).removedTask)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun endingRemovesTheTaskHidden() {
        val controller = org.robolectric.Robolectric.buildActivity(CallActivity::class.java).create().start().resume()
        controller.pause().stop()
        val activity = controller.get()
        activity.finish()
        assertTrue(Shadow.extract<TaskShadowActivity>(activity).removedTask)
        assertTrue(activity.isFinishing)
    }
}

/**
 * Robolectric's ShadowActivity, recording that finishAndRemoveTask was called (its own marks the activity finished for
 * finish and finishAndRemoveTask alike).
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/feature/call/CallScreenSecurityTest.kt#CallScreenSecurityTest
 */
@Implements(Activity::class)
class TaskShadowActivity : ShadowActivity() {
    var removedTask = false

    @Implementation
    override fun finishAndRemoveTask() {
        removedTask = true
        super.finishAndRemoveTask()
    }
}
