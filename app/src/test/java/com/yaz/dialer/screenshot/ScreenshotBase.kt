package com.yaz.dialer.screenshot

import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.yaz.dialer.feature.call.LocalCallClock
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.di.appModule
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.checkScreen
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import kotlinx.coroutines.Dispatchers
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.TimeZone
import com.yaz.dialer.core.shortcuts.awaitShortcutWork

// The one instant every screenshot test draws at: 2026-12-03T12:00:00Z, the day the pictures were first recorded.
// Ported from Frontr's ScreenshotBase
// https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#FIXED_NOW
const val FIXED_NOW = 1_796_299_200_000L

/**
 * What every screenshot test of Dialer shares: a screen drawn on a phone and a tablet, by day and by night, and
 * compared with the pictures kept in src/test/screenshots. Ported from Frontr's ScreenshotBase
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#ScreenshotBase
 * which takes it from Now in Android's captureMultiDevice and captureForDevice
 * https://github.com/android/nowinandroid/blob/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureMultiDevice
 * (the screen's size set through Robolectric's qualifiers, inspection mode on, one picture each, pixel for pixel).
 * The frame around the screen is MainActivity's DialerSurface (DialerTheme, the quiet glass look, the ground), which
 * reads the settings store and the activity's bars, so it is rebuilt here from the same calls.
 * not ported: captureMultiTheme, generateDescription, DefaultTestDevices' foldable, captureForDevice's
 * checkRoboAccessibility (platform: Dialer draws its own scheme, no foldable variant, no accessibility-check library
 * in the shared catalogue)
 */
// The clock, as Frontr's: Robolectric's ShadowSystem#currentTimeMillis answers SystemClock's time in the classes it
// instruments (com.yaz.dialer here), and SystemClock.setCurrentTimeMillis moves the paused looper's clock.
// Not intercepted: java.time's now() reads the JDK's own clock.
@OptIn(ExperimentalRoborazziApi::class)
@Config(instrumentedPackages = ["com.yaz.dialer"])
abstract class ScreenshotBase {

    // Outer to the compose rule (order 0 runs first), so the clock and the zone are set before the activity starts.
    @get:Rule(order = 0)
    val fixedClock = object : ExternalResource() {
        private var zone: TimeZone? = null

        override fun before() {
            zone = TimeZone.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            SystemClock.setCurrentTimeMillis(FIXED_NOW)
        }

        // After the compose rule has closed the activity: the shortcuts' work its screens started ends here, before
        // Robolectric resets the sandbox it works in (core/shortcuts' awaitShortcutWork).
        override fun after() {
            awaitShortcutWork()
            TimeZone.setDefault(zone)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<ComponentActivity>()

    // The screens read their stores through Koin, so it is started with the app's own module, as Frontr's
    // SettingsScreenshotTest starts it: the stores read an empty files folder, which gives the defaults.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#startKoinOnce
    @Before
    fun startKoinOnce() {
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule)
        }
    }

    @After
    fun stopKoinAgain() = stopKoin()

    /** The app's settings store, as the screens read it. */
    protected val settings: SettingsStore get() = GlobalContext.get().get()

    // Now in Android's DefaultTestDevices, phone and tablet, as Frontr's.
    private val devices = listOf(
        "phone" to "w411dp-h914dp-420dpi",
        "tablet" to "w1280dp-h800dp-320dpi"
    )

    private var pictures = 0

    private val options = RoborazziOptions(
        // Pixel-perfect, as Now in Android's DefaultRoborazziOptions: a word changed is a change.
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    // The frame of every picture: DialerSurface's theme, look and ground. [plain] is Settings' "Glass effects" off,
    // as DialerSurface passes settings.glass to rememberGlassLook. The fixed scheme, not the wallpaper's, so a picture
    // does not move with the machine's colours.
    // [scheme], when given, stands for the phone's wallpaper scheme (PhoneSchemes, point 169) in place of the fixed one,
    // laid by MaterialTheme over DialerTheme so its type and motion stay the app's.
    @Composable
    private fun Frame(night: Boolean, plain: Boolean, picture: Int, scheme: ColorScheme? = null, body: @Composable () -> Unit) {
        // The call timer reads the fixed clock, so a picture never shows a moving second.
        CompositionLocalProvider(LocalInspectionMode provides true, LocalCallClock provides { FIXED_NOW }) {
            DialerTheme(darkTheme = night, dynamicColor = false) {
                val inner: @Composable () -> Unit = {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, !plain, quiet = true, liquidZones = true)
                    // DialerSurface's LocalLeftHanded, read from the same store.
                    CompositionLocalProvider(
                        LocalGlass provides look,
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                        LocalLeftHanded provides settings.current.leftHanded
                    ) {
                        key(picture) {
                            Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                                body()
                            }
                        }
                    }
                }
                // Without a scheme, the frame as it always was, so no recorded picture moves.
                // With one, DialerTheme's own MaterialExpressiveTheme call again, its colours the scheme's.
                if (scheme == null) {
                    inner()
                } else {
                    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), typography = MaterialTheme.typography, content = inner)
                }
            }
        }
    }

    // capture's own steps for one picture on the phone at [night], under [scheme] (the phone's SPEC_2026 schemes,
    // PhoneSchemes, point 169): the qualifiers, the content, settle, interact, settle, the picture.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#capture
    // not ported: devices' tablet, the night loop, plain (point 169)
    protected fun captureScheme(
        name: String,
        scheme: ColorScheme,
        night: Boolean,
        interact: () -> Unit = {},
        window: Boolean = false,
        held: Boolean = false,
        body: @Composable () -> Unit
    ) {
        val (device, qualifiers) = devices.first()
        check(device == "phone")
        RuntimeEnvironment.setQualifiers(qualifiers)
        val picture = pictures++
        compose.mainClock.autoAdvance = !held
        compose.activity.setContent { Frame(night, plain = false, picture = picture, scheme = scheme, body = body) }
        settle(held)
        landed(held, name)
        interact()
        settle(held)
        landed(held, name)
        val path = "src/test/screenshots/$name.png"
        if (window) {
            captureScreenRoboImage(path, roborazziOptions = options)
        } else {
            compose.onRoot().captureRoboImage(path, roborazziOptions = options)
        }
        checkScreen(path)
    }

    // As captureForDevice: the qualifiers first, then the content set on the activity again; [interact] taps what the
    // picture should show opened, once the screen has settled.
    // [window] takes the picture with Roborazzi's captureScreenRoboImage, which draws a dialog's window too.
    // [plain] draws the phone only, as `<name>_plain_phone_*`.
    // [held] stops the test clock for a page whose mark or field never rests (an infinite animation keeps
    // waitForIdle busy for ever): the clock is moved by hand, half a second, so the page is drawn once settled.
    protected fun capture(
        name: String,
        interact: () -> Unit = {},
        window: Boolean = false,
        plain: Boolean = false,
        held: Boolean = false,
        body: @Composable () -> Unit
    ) {
        (if (plain) devices.take(1) else devices).forEach { (device, qualifiers) ->
            RuntimeEnvironment.setQualifiers(qualifiers)
            listOf(false, true).forEach { night ->
                // The activity keeps the saved state of the screen drawn before (a section opened, a scroll): a key per
                // picture gives each its own, so a tap in one does not decide the next.
                val picture = pictures++
                compose.mainClock.autoAdvance = !held
                compose.activity.setContent { Frame(night, plain, picture, body = body) }
                settle(held)
                landed(held, name)
                interact()
                settle(held)
                landed(held, name)
                val path = "src/test/screenshots/${name}${if (plain) "_plain" else ""}_${device}_${if (night) "dark" else "light"}.png"
                if (window) {
                    captureScreenRoboImage(path, roborazziOptions = options)
                } else {
                    compose.onRoot().captureRoboImage(path, roborazziOptions = options)
                }
                checkScreen(path)
            }
        }
    }

    // Edge pictures, phone and day only: the screen at 200 % text and on a 360 dp phone. The font scale is set
    // before the content and put back after, as Frontr's captureEdge.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    protected fun captureEdge(
        name: String,
        interact: () -> Unit = {},
        window: Boolean = false,
        held: Boolean = false,
        body: @Composable () -> Unit
    ) {
        val savedQualifiers = RuntimeEnvironment.getQualifiers()
        val savedFontScale = RuntimeEnvironment.getFontScale()
        try {
            listOf(
                Triple("font200", "w411dp-h914dp-420dpi", 2f),
                Triple("narrow", "w360dp-h760dp-xhdpi", 1f)
            ).forEach { (edge, qualifiers, fontScale) ->
                RuntimeEnvironment.setQualifiers(qualifiers)
                RuntimeEnvironment.setFontScale(fontScale)
                val picture = pictures++
                compose.mainClock.autoAdvance = !held
                compose.activity.setContent { Frame(night = false, plain = false, picture = picture, body = body) }
                settle(held)
                landed(held, name)
                interact()
                settle(held)
                landed(held, name)
                val path = "src/test/screenshots/${name}_edge_${edge}.png"
                if (window) {
                    captureScreenRoboImage(path, roborazziOptions = options)
                } else {
                    compose.onRoot().captureRoboImage(path, roborazziOptions = options)
                }
                checkScreen(path)
            }
        } finally {
            RuntimeEnvironment.setQualifiers(savedQualifiers)
            if (RuntimeEnvironment.getFontScale() != savedFontScale) RuntimeEnvironment.setFontScale(savedFontScale)
        }
    }

    private fun settle(held: Boolean) {
        if (held) compose.mainClock.advanceTimeBy(500L) else compose.waitForIdle()
    }

    // The clock held, frames laid out one by one while what the picture must show is absent, as swapMidpoint waits for
    // its keys ("Hide"), the main looper idled between them so a result handed to it lands; bounded by [limit] frames,
    // past which the test fails naming [what].
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint
    // not ported: setContent, captureRoboImage, assertExists, assertCountEquals (in app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint)
    protected fun framesUntil(what: String, limit: Int = 600, present: () -> Boolean) {
        var frames = 0
        while (!present()) {
            check(frames++ < limit) { "$what never appeared in $limit frames" }
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeByFrame()
        }
    }

    // The work a page starts off the main thread (a photo read and decoded on Dispatchers.IO, a place worked out on
    // Dispatchers.Default) leaves no node to wait for. Both dispatchers run on kotlinx's one CoroutineScheduler, whose
    // toString tells what it holds: the blocking tasks not yet finished, the CPUs acquired by running tasks, the two
    // global queues. It is asked until it holds nothing: each result is then posted to the main looper, which the next
    // frames or settle run, in the order the pictures were recorded with (the looper is not idled here, the test clock
    // does not move). Bounded by [limitMillis] of real time, past which the test fails naming [what].
    // Every capture also waits here through [landed], before interact() and before the picture.
    // https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/1.10.2/kotlinx-coroutines-core/jvm/src/scheduling/CoroutineScheduler.kt#toString
    // not ported: worker states, running workers queues, Pool Size, created workers (platform: queues, CPUs and
    // blocking tasks already tell)
    protected fun offMainDone(what: String, limitMillis: Long = 30_000) {
        val end = System.currentTimeMillis() + limitMillis
        while (offMainBusy()) {
            check(System.currentTimeMillis() < end) { "$what never ended off the main thread in ${limitMillis / 1000} s: $coroutineScheduler" }
            Thread.onSpinWait()
        }
    }

    // https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/1.10.2/kotlinx-coroutines-core/jvm/src/scheduling/CoroutineScheduler.kt#toString
    // not ported: worker states, running workers queues, Pool Size, created workers (platform: queues, CPUs and
    // blocking tasks already tell)
    private fun offMainBusy(): Boolean {
        val state = coroutineScheduler.toString()
        return listOf("blocking tasks = ", "CPUs acquired = ", "global CPU queue size = ", "global blocking queue size = ").any { counter ->
            Regex(Regex.escape(counter) + "(\\d+)").find(state)?.groupValues?.get(1)?.toInt() != 0
        }
    }

    // A load ended during the settle leaves its result on the main looper: ask the scheduler first, then the looper,
    // 10 rounds at most. A held page gets no settle (it moves the clock), so nothing comes due after its idle().
    // https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowLooper.java#isIdle
    private fun landed(held: Boolean, what: String) {
        var rounds = 0
        do {
            check(rounds++ < 10) { "$what still has work after 10 rounds: $coroutineScheduler" }
            offMainDone(what)
            shadowOf(Looper.getMainLooper()).idle()
            if (!held) settle(held)
        } while (offMainBusy() || !shadowOf(Looper.getMainLooper()).isIdle)
    }

    // Dispatchers.Default is kotlinx's DefaultScheduler, a SchedulerCoroutineDispatcher holding its scheduler in the
    // private coroutineScheduler (Dispatchers.IO hands its tasks to the same one).
    // https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/1.10.2/kotlinx-coroutines-core/jvm/src/scheduling/CoroutineScheduler.kt#CoroutineScheduler
    private val coroutineScheduler: Any by lazy {
        var type: Class<*>? = Dispatchers.Default.javaClass
        while (type != null && type.declaredFields.none { it.name == "coroutineScheduler" }) type = type.superclass
        checkNotNull(type) { "Dispatchers.Default holds no coroutineScheduler" }
            .getDeclaredField("coroutineScheduler").apply { isAccessible = true }.get(Dispatchers.Default)!!
    }
}
