package com.yaz.dialer.feature.call

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.yaz.dialer.MainActivity
import com.yaz.dialer.core.call.AccelerometerListener
import com.yaz.dialer.core.call.AnswerProximitySensor
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.ProximitySensor
import com.yaz.dialer.core.call.PseudoScreenState
import com.yaz.dialer.core.system.setSecureScreen
import com.yaz.dialer.ui.theme.DialerSurface
import org.koin.android.ext.android.inject

/**
 * The call screen. Shown over the lock screen and allowed to turn the
 * screen on, as an incoming call must be. It holds no call itself: it
 * shows [CallStore] and closes once the last call is over.
 */
class CallActivity : ComponentActivity(), PseudoScreenState.StateChangedListener {

    private val calls: CallStore by inject()

    // The proximity rules during a call (ProximitySensor, InCallPresenter's in the model) and while a call rings with
    // the display off (AnswerProximitySensor over PseudoScreenState, AnswerScreenPresenter's and InCallPresenter's):
    // created and owned here only, torn down with the screen.
    private var proximitySensor: ProximitySensor? = null
    private val pseudoScreenState = PseudoScreenState()
    private var answerProximitySensor: AnswerProximitySensor? = null
    private var answerCallId = -1
    private var touchDownWhenPseudoScreenOff = false
    private var pseudoScreenOn by mutableStateOf(true)

    // The in-call keypad's presenter and the hardware keys' DtmfKeyListener over it, as LineageOS InCallUI's
    // DialpadFragment makes its dtmfKeyListener (onCreateView); the keypad is "visible" while its UI is ready on the
    // presenter (the panel shown).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#L143-L153
    private val dialpadPresenter by lazy { DialpadPresenter(calls) }
    private val dtmfKeyListener by lazy { DtmfKeyListener(dialpadPresenter) }

    // InCallActivity's isVisible (true between onStart and onStop) and allowOrientationChange (false: the manifest's
    // nosensor holds at first).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L139-L149
    private var isVisible = false
    private var allowOrientationChange = false

    // The replies of a ringing call shown (the model's SmsBottomSheetFragment, a dialog of its own that Back dismisses
    // before the activity hears it): told by the call screen.
    private var smsBottomSheetShown = false

    // The screen opened from the call island, as its opener's intent says (FROM_ISLAND): Back folds into it then only.
    private var fromIsland by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setWindowFlags()
        // No other app's floating window over the call: nothing can lay a
        // false button over Answer or Hang up.
        window.setHideOverlayWindows(true)
        // No screenshot, recording or casting of the call screen, for the whole call (requests.md point 5):
        // Mihon's setSecureScreen, ported into core/system/AdvancedProtection.kt
        // https://github.com/mihonapp/mihon/blob/main/app/src/main/java/eu/kanade/tachiyomi/util/view/WindowExtensions.kt#setSecureScreen
        window.setSecureScreen(true)
        fromIsland = intent?.getBooleanExtra(FROM_ISLAND, false) == true
        answerFrom(intent)

        val sensor = ProximitySensor(this, AccelerometerListener(this))
        proximitySensor = sensor
        // CallStore's calls and route, to the proximity rules, for as long as the screen lives (shown or not: a call
        // goes on behind another app, as InCallPresenter's listeners hear it).
        lifecycleScope.launch {
            calls.state.collect { state ->
                sensor.onStateChange(state)
                sensor.onAudioStateChanged(state.route)
                onCallsChanged(state)
            }
        }

        setContent {
            val state by calls.state.collectAsState()
            var keypad by rememberSaveable { mutableStateOf(false) }

            // Nothing left to show: the last call ended and was said so.
            LaunchedEffect(state.calls.isEmpty()) {
                if (state.calls.isEmpty()) finish()
            }

            // The keypad shown or hidden, InCallActivity's showDialpadFragment telling the ProximitySensor.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L782-L785
            LaunchedEffect(keypad) { proximitySensor?.onDialpadVisible(keypad) }
            val primary = state.primary

            // Back during a call: the screen folds into the island's place at the top, then closes;
            // the island takes it from there (it grew out of the island on the way in). Its bounds 0 to 1: the
            // spring's first arrival on 1 ends the animation with BoundReached (requests.md point 87), the screen
            // never passes the island's size and closes without waiting for the spring's rest.
            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation-core/src/commonMain/kotlin/androidx/compose/animation/core/Animatable.kt#updateBounds
            val fold = androidx.compose.runtime.remember {
                androidx.compose.animation.core.Animatable(0f).apply { updateBounds(lowerBound = 0f, upperBound = 1f) }
            }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            // Only toward an island that is there: the screen opened from it, as its opener says in the intent
            // (FROM_ISLAND, read from getIntent as the model reads its extras, again on each new intent); opened from the
            // lock screen, the notice or another app, Back is the model's default, super.onBackPressed (point 154).
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onBackPressed
            val folding = fromIsland && primary != null && (primary.phase == CallPhase.ACTIVE || primary.phase == CallPhase.DIALING || primary.phase == CallPhase.HOLDING)
            DialerSurface {
                // The fold is a move and a scale: the default spatial spring of DialerTheme's expressive motion scheme,
                // read inside the theme.
                // https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#expressive
                // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt#defaultSpatialSpec
                val foldSpec = androidx.compose.material3.MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
                androidx.activity.compose.BackHandler(folding && fold.value == 0f) {
                    scope.launch {
                        fold.animateTo(1f, foldSpec)
                        finish()
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                        else @Suppress("DEPRECATION") overridePendingTransition(0, 0)
                    }
                }
                androidx.compose.foundation.layout.BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    // The island's own bounds in the main screen's top row (CallIsland.kt's islandSmall, in the room
                    // tabsIslandRoom gives it, laid as TabFrame lays it, Left-handed as DialerSurface provides it): its
                    // top, its size and its middle, so the fold ends on the island itself.
                    val (room, middleX) = tabsIslandRoom(maxWidth, com.yaz.dialer.ui.component.LocalLeftHanded.current)
                    val island = islandSmall(room)
                    val top = with(density) { island.top.toPx() }
                    val w = constraints.maxWidth.toFloat()
                    val h = constraints.maxHeight.toFloat()
                    val pillW = with(density) { island.width.toPx() }
                    val pillH = with(density) { island.height.toPx() }
                    val shiftX = with(density) { middleX.toPx() } - w / 2f
                    val corner = with(density) { IslandCorner.toPx() }
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer {
                            val t = fold.value
                            if (t > 0f) {
                                // One scale for both sides (nothing is squashed), down to the island's width;
                                // the top and the bottom close in on the island's line meanwhile, and the middle
                                // moves onto the island's (beside a tablet's side dock); its corners end as the island's.
                                val middle = top + pillH / 2f
                                val sc = 1f + (pillW / w - 1f) * t
                                val tall = h + (pillH / sc - h) * t
                                val from = (middle - tall / 2f) * t
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, (middle / h).coerceIn(0f, 1f))
                                scaleX = sc
                                scaleY = sc
                                translationX = shiftX * t
                                shape = androidx.compose.foundation.shape.GenericShape { size, _ ->
                                    val r = minOf(tall / 2f, corner / sc) * t
                                    addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, from, size.width, from + tall, androidx.compose.ui.geometry.CornerRadius(r, r)))
                                }
                                clip = true
                                alpha = 1f - t * t * 0.7f
                            }
                        }
                    ) {
                        CallScreen(
                            state = state,
                            keypadOpen = keypad,
                            onKeypad = { keypad = it },
                            // CallButtonPresenter#addCallClicked: InCallPresenter's, once while the screen shows.
                            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#addCallClicked
                            // not ported: automaticallyMutedByAddCall, refreshMuteState (in app/src/main/java/com/yaz/dialer/core/call/CallStore.kt#addCallClicked)
                            onAddCall = { calls.addCallClicked(this@CallActivity) },
                            actions = calls,
                            dialpadPresenter = dialpadPresenter,
                            onReplying = { smsBottomSheetShown = it }
                        )
                    }
                    // InCallActivity's pseudoBlackScreenOverlay (incall_screen.xml: match_parent, #000000, gone, keepScreenOn):
                    // the screen faked off over everything while the ringing phone is against something; its touches
                    // never reach the screen (dispatchTouchEvent below).
                    if (!pseudoScreenOn) {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                    }
                }
            }
        }
    }

    // InCallActivity#onStart and #onStop tell InCallPresenter's onUiShowing, which tells the ProximitySensor.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L433-L435
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L523-L525
    // Its isVisible set there too, and showMainInCallFragment run once shown, as the model's onStart does.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L420-L426
    // InCallPresenter#onUiShowing(true) also calls refreshMuteState: Add call may be taken again, the call's voice back.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallPresenter.java#onUiShowing
    // not ported: updateIsChangingConfigurations, inCallUiListeners, inCallActivity's fragment (in app/src/main/java/com/yaz/dialer/feature/call/CallActivity.kt#showMainInCallFragment)
    override fun onStart() {
        super.onStart()
        isVisible = true
        showMainInCallFragment(calls.state.value)
        calls.screenShown(true)
        calls.refreshMuteState()
        proximitySensor?.onInCallShowing(true)
    }

    override fun onStop() {
        isVisible = false
        calls.screenShown(false)
        proximitySensor?.onInCallShowing(false)
        super.onStop()
    }

    // InCallActivity#onResume and #onPause: the pseudo screen state listened to while in front.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L481-L483
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#L497
    override fun onResume() {
        super.onResume()
        pseudoScreenState.addListener(this)
        onPseudoScreenStateChanged(pseudoScreenState.isOn())
    }

    override fun onPause() {
        super.onPause()
        pseudoScreenState.removeListener(this)
    }

    /**
     * A ringing call's answer screen, as AnswerScreenPresenter's constructor makes it: the AnswerProximitySensor when
     * shouldUse says so, else the pseudo screen on; then each new state handed to it (DialerCall's listener).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/AnswerScreenPresenter.java#L66-L71
     */
    private fun onCallsChanged(state: CallsState) {
        // InCallActivity#onPrimaryCallStateChanged: the screen shown for the calls again, its orientation with it.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onPrimaryCallStateChanged
        showMainInCallFragment(state)
        answerProximitySensor?.onDialerCallUpdate(state)
        val call = state.primary?.takeIf { it.phase == CallPhase.RINGING } ?: return
        if (call.id == answerCallId) return
        answerCallId = call.id
        // The answer screen of the call before goes with its sensor: AnswerProximitySensor's cleanup, its lock released
        // and its call no longer followed, before the new one takes its place.
        answerProximitySensor?.cleanup()
        answerProximitySensor = null
        if (AnswerProximitySensor.shouldUse(this, call)) {
            answerProximitySensor = AnswerProximitySensor(this, call.id, pseudoScreenState)
        } else {
            pseudoScreenState.setOn(true)
        }
    }

    /**
     * InCallActivity#onPseudoScreenStateChanged: the black overlay shown while the pseudo screen is off, keeping the
     * screen on as its view's keepScreenOn does.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onPseudoScreenStateChanged
     * not ported: LogUtil (its line: the app logs nothing of a call)
     */
    override fun onPseudoScreenStateChanged(isOn: Boolean) {
        pseudoScreenOn = isOn
        if (isOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /**
     * For some touch related issue, turning off the screen can be faked by drawing a black view over
     * the activity. All touch events started when the screen is "off" is rejected.
     *
     * InCallActivity#dispatchTouchEvent (Apache-2.0).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#dispatchTouchEvent
     * not ported: LogUtil (its line: the app logs nothing of a call)
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // Reject any gesture that started when the screen is in the fake off state.
        if (touchDownWhenPseudoScreenOff) {
            if (event.action == MotionEvent.ACTION_UP) {
                touchDownWhenPseudoScreenOff = false
            }
            return true
        }
        // Reject all touch event when the screen is in the fake off state.
        if (!pseudoScreenState.isOn()) {
            if (event.action == MotionEvent.ACTION_DOWN) {
                touchDownWhenPseudoScreenOff = true
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    /**
     * InCallActivity#setWindowFlags: shown over the lock screen, touches "too fat" (a cheek) filtered out, and the screen
     * turned on unless the sound goes to Bluetooth and no call rings. The audio route is CallStore's (AudioModeProvider's
     * in the model), the incoming call its ringing one (CallList's getIncomingCall). FLAG_SHOW_WHEN_LOCKED and
     * FLAG_TURN_SCREEN_ON are deprecated since API 27: Activity#setShowWhenLocked and Activity#setTurnScreenOn stand for
     * them; FLAG_IGNORE_CHEEK_PRESSES is still a window flag.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#setWindowFlags
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#getAudioRoute
     */
    private fun setWindowFlags() {
        // Allow the activity to be shown when the screen is locked and filter out touch events that are
        // "too fat".
        setShowWhenLocked(true)
        val flags = WindowManager.LayoutParams.FLAG_IGNORE_CHEEK_PRESSES

        // When the audio stream is not via Bluetooth, turn on the screen once the activity is shown.
        // When the audio stream is via Bluetooth, turn on the screen only for an incoming call.
        val audioRoute = getAudioRoute()
        setTurnScreenOn(audioRoute != AudioRoute.Kind.BLUETOOTH || getIncomingCall(calls.state.value) != null)

        window.addFlags(flags)
    }

    private fun getAudioRoute(): AudioRoute.Kind? = calls.state.value.route?.kind

    /**
     * InCallActivity#finish: the activity ends with its task (finishAndRemoveTask), the call screen being the only
     * activity of its own task and out of the recent apps, so nothing is left to go back to.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#finish
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#shouldCloseActivityOnFinish
     * not ported: LogUtil (the app logs nothing of a call)
     * not ported: InCallPresenter's isInCallUiLocked (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
     * (the replies and the written reply, the model's two locks, are panels of the call screen and leave with the call)
     */
    override fun finish() {
        if (shouldCloseActivityOnFinish()) {
            // When user select incall ui from recents after the call is disconnected, it tries to launch
            // a new InCallActivity but InCallPresenter is already teared down at this point, which causes
            // crash.
            // By calling finishAndRemoveTask() instead of finish() the task associated with
            // InCallActivity is cleared completely. So system won't try to create a new InCallActivity in
            // this case.
            super.finishAndRemoveTask()
        }
    }

    private fun shouldCloseActivityOnFinish(): Boolean {
        if (!isVisible) {
            // allowing activity to be closed because it's not visible
            return true
        }

        // activity is visible and has no locks, allowing activity to close
        return true
    }

    /**
     * InCallActivity#onBackPressed, in its order: nothing while the screen is not shown; the keypad hidden first (the
     * call screen's BackHandler, as showDialpadFragment(false)); while a call rings, Back ignored, the replies closed
     * first when they show (the model's SmsBottomSheetFragment is a dialog Back dismisses before the activity); else the
     * default behaviour (the dispatcher: the fold into the island, else the end).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onBackPressed
     * not ported: LogUtil (the app logs nothing of a call)
     * not ported: getCallCardFragmentVisible (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
     */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!isVisible) {
            return
        }

        if (isDialpadVisible()) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
            return
        }

        if (getIncomingCall(calls.state.value) != null) {
            // Ignore the press of the back key when an incoming call is ringing
            if (smsBottomSheetShown) {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
            return
        }

        // Nothing special to do. Fall back to the default behavior.
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    /**
     * InCallActivity#setAllowOrientationChange: the requested orientation free (the user's, never upside down) while the
     * screen may turn, else the sensor ignored.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#setAllowOrientationChange
     * not ported: enableInCallOrientationEventListener (point 105)
     * (InCallOrientationEventListener tells the video provider the phone's angle: a port of its own with VideoCallPresenter's)
     */
    fun setAllowOrientationChange(allowOrientationChange: Boolean) {
        if (this.allowOrientationChange == allowOrientationChange) {
            return
        }
        this.allowOrientationChange = allowOrientationChange
        if (!allowOrientationChange) {
            requestedOrientation = ACTIVITY_PREFERENCE_DISALLOW_ROTATION
        } else {
            requestedOrientation = ACTIVITY_PREFERENCE_ALLOW_ROTATION
        }
    }

    /**
     * InCallActivity#showMainInCallFragment's first steps: nothing before onStart, then "Only video call ui allows
     * orientation change".
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#showMainInCallFragment
     * not ported: Trace, LogUtil, isInShowMainInCallFragment (no reentrance: one call, no fragment transaction)
     * not ported: getShouldShowAnswerUi, getShouldShowRttUi and the fragment transactions (in app/src/main/java/com/yaz/dialer/feature/call/CallScreen.kt#CallScreen)
     */
    private fun showMainInCallFragment(state: CallsState) {
        // If the activity's onStart method hasn't been called yet then defer doing any work.
        if (!isVisible) {
            return
        }
        val shouldShowVideoUi = getShouldShowVideoUi(state)
        // Only video call ui allows orientation change.
        setAllowOrientationChange(shouldShowVideoUi)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // The intent stashed so that getIntent gives the new one: whether this showing came from the island (point 154).
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onNewIntent
        fromIsland = intent.getBooleanExtra(FROM_ISLAND, false)
        answerFrom(intent)
    }

    // InCallPresenter's tearDown of its ProximitySensor; the answer screen's sensor cleaned up with it.
    override fun onDestroy() {
        proximitySensor?.tearDown()
        proximitySensor = null
        answerProximitySensor?.cleanup()
        answerProximitySensor = null
        super.onDestroy()
    }

    /**
     * The keys during a call, LineageOS InCallUI's InCallActivity#onKeyUp and #onKeyDown: CALL answers, swaps or takes
     * back a call (CallStore's handleCallKey) and is always consumed, CAMERA consumed, the volume keys passed on, MUTE
     * turns the microphone off or on, SLASH and EQUALS fall out; the other keys go to the keypad, while it shows, as
     * DTMF tones (onDialerKeyDown and onDialerKeyUp below). TelecomAdapter's mute is CallStore's (the InCallService's
     * setMuted), AudioModeProvider's isMuted the calls' state.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onKeyUp
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#onKeyDown
     * not ported: the LogUtil.e line of KEYCODE_CALL and SLASH's view dump (LogUtil.isVerboseEnabled: the app logs
     * nothing of a call, so SLASH falls out)
     */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isDialpadVisible() && onDialerKeyUp(event)) {
            return true
        }

        if (keyCode == KeyEvent.KEYCODE_CALL) {
            // Always consume KEYCODE_CALL to ensure the PhoneWindow won't do anything with it.
            return true
        }

        return super.onKeyUp(keyCode, event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_CALL -> {
                calls.handleCallKey()
                // Always consume KEYCODE_CALL to ensure the PhoneWindow won't do anything with it.
                return true
            }

            // Note that KEYCODE_ENDCALL isn't handled here as the standard system-wide handling of it
            // is exactly what's needed, namely
            // (1) "hang up" if there's an active call, or
            // (2) "don't answer" if there's an incoming call.
            // (See PhoneWindowManager for implementation details.)

            KeyEvent.KEYCODE_CAMERA ->
                // Consume KEYCODE_CAMERA since it's easy to accidentally press the camera button.
                return true

            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> {
                // Ringer silencing handled by PhoneWindowManager.
            }

            KeyEvent.KEYCODE_MUTE -> {
                calls.mute(!calls.state.value.muted)
                return true
            }

            KeyEvent.KEYCODE_SLASH -> {
                // When verbose logging is enabled, dump the view for debugging/testing purposes.
            }

            KeyEvent.KEYCODE_EQUALS -> {}

            else -> {} // fall out
        }

        // Pass other key events to DialpadFragment's "onDialerKeyDown" method in case the user types
        // in DTMF (Dual-tone multi-frequency signaling) code.
        if (isDialpadVisible() && onDialerKeyDown(event)) {
            return true
        }

        return super.onKeyDown(keyCode, event)
    }

    // InCallActivity's getDialpadFragment() != null && dialpadFragment.isVisible(): the keypad's UI ready on its
    // presenter.
    private fun isDialpadVisible(): Boolean = dialpadPresenter.ui != null

    /**
     * LineageOS InCallUI's DialpadFragment#onDialerKeyDown and #onDialerKeyUp: a key handed to the DtmfKeyListener,
     * which plays its DTMF tone on the down and stops it on the up.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#onDialerKeyDown
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/DialpadFragment.java#onDialerKeyUp
     * not ported: the Log.d lines (the app logs nothing of a call)
     */
    private fun onDialerKeyDown(event: KeyEvent): Boolean {
        return dtmfKeyListener.onKeyDown(event)
    }

    /** Called externally (from InCallScreen) to cancel the last DTMF Tone played. */
    private fun onDialerKeyUp(event: KeyEvent): Boolean {
        return dtmfKeyListener.onKeyUp(event)
    }

    /** Answer pressed in the incoming call notification. */
    private fun answerFrom(intent: Intent?) {
        val id = intent?.getIntExtra(EXTRA_ANSWER, -1) ?: -1
        if (id >= 0) {
            calls.answer(id)
            intent?.removeExtra(EXTRA_ANSWER)
        }
    }

    companion object {
        const val EXTRA_ANSWER = "answer"

        // The island's opener says the screen comes from it, as the model's getIntent puts its own IntentExtraNames.
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#getIntent
        const val FROM_ISLAND = "from_island"
    }
}

// InCallOrientationEventListener's two preferences: SCREEN_ORIENTATION_USER so that reverse-portrait is not allowed,
// and the sensor ignored.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallOrientationEventListener.java#L56-L60
// We use SCREEN_ORIENTATION_USER so that reverse-portrait is not allowed.
internal const val ACTIVITY_PREFERENCE_ALLOW_ROTATION = ActivityInfo.SCREEN_ORIENTATION_USER

internal const val ACTIVITY_PREFERENCE_DISALLOW_ROTATION = ActivityInfo.SCREEN_ORIENTATION_NOSENSOR

/**
 * CallList#getIncomingCall over CallStore's calls: the call ringing (INCOMING and CALL_WAITING are both RINGING here).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getIncomingCall
 * not ported: getFirstCallWithState (CallStore's list read with firstOrNull)
 */
internal fun getIncomingCall(state: CallsState): CallInfo? {
    val call = state.calls.firstOrNull { it.phase == CallPhase.RINGING }
    return call
}

/**
 * CallList#getFirstCall over CallStore's calls: the incoming one, else the one being placed, else the active one, else
 * the one that ended (DISCONNECTING and DISCONNECTED are both ENDED here).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/CallList.java#getFirstCall
 * not ported: getPendingOutgoingCall (platform: CallPendingActivity's CONNECTING state never reaches CallStore)
 * not ported: getOutgoingCall, getDisconnectingCall, getDisconnectedCall, getFirstCallWithState (CallStore's phases read with firstOrNull)
 */
internal fun getFirstCall(state: CallsState): CallInfo? {
    var result = getIncomingCall(state)
    if (result == null) {
        result = state.calls.firstOrNull { it.phase == CallPhase.DIALING }
    }
    if (result == null) {
        result = state.calls.firstOrNull { it.phase == CallPhase.ACTIVE }
    }
    if (result == null) {
        result = state.calls.firstOrNull { it.phase == CallPhase.ENDED }
    }
    return result
}

/**
 * InCallActivity#getShouldShowVideoUi: the first call is a video call.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/InCallActivity.java#getShouldShowVideoUi
 * not ported: LogUtil (the app logs nothing of a call)
 * not ported: hasSentVideoUpgradeRequest, hasReceivedVideoUpgradeRequest (platform: CallInfo carries no video upgrade request)
 * not ported: ShouldShowUiResult (a Boolean: the call itself is not needed here)
 */
internal fun getShouldShowVideoUi(state: CallsState): Boolean {
    val call = getFirstCall(state) ?: return false

    if (call.video) {
        return true
    }

    return false
}

// TelecomAdapter's key, the one the dialpad's isAddCallMode reads.
// https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/TelecomAdapter.java#L39
private const val ADD_CALL_MODE_KEY = "add_call_mode"

/**
 * The in-call screen's Add call: the dialer brought up in add call mode. LineageOS InCallUI's TelecomAdapter#addCall
 * (Apache-2.0); the model starts it from its InCallService, here from the call screen [context], the intent explicit to
 * the app's own MainActivity so no other dialer answers it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/TelecomAdapter.java#addCall
 * not ported: the LogUtil lines (the app logs nothing of a call)
 */
internal fun addCall(context: android.content.Context) {
    val intent = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_DIAL)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // when we request the dialer come up, we also want to inform
    // it that we're going through the "add call" option from the
    // InCallScreen / PhoneUtils.
    intent.putExtra(ADD_CALL_MODE_KEY, true)
    try {
        context.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        // This is rather rare but possible.
        // Note: this method is used even when the phone is encrypted. At that moment
        // the system may not find any Activity which can accept this Intent.
    }
}
