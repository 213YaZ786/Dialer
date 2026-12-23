package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.ContactsContract
import android.telephony.SubscriptionManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.drawToBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.yaz.dialer.feature.call.PanelFadeThroughDelayMillis
import com.yaz.dialer.feature.call.getDurationMillis
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerTheme
import org.robolectric.RuntimeEnvironment
import com.yaz.dialer.core.call.AudioRoute
import com.yaz.dialer.core.call.CallInfo
import com.yaz.dialer.core.call.CallPhase
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.CallsState
import com.yaz.dialer.core.call.Participant
import com.yaz.dialer.core.dial.ContactLook
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.data.contacts.PhoneBook
import com.yaz.dialer.feature.call.CallScreen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSubscriptionManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

/**
 * The call screen, drawn by the app's own CallScreen (CallActivity's content) over fixed calls, as
 * NumberScreenshotTest draws the number page: the real CallStore and PhoneBook from the app's Koin module, the
 * calls handed in as CallActivity hands in CallStore's state. The phone's contacts are a provider of the test on
 * Android's contacts authority, so PhoneBook, ContactLook and the poster read them through their own queries:
 * Calls' people, and one person whose poster was chosen in Contacts (a gradient photo, no face).
 * Written as Frontr's SettingsScreenshotTest draws the real screen
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * The clock is held: the ringing and the hold's breath never rest. Each picture waits for the work
 * done off the main thread (the caller's place, the poster's photo) to land before it is taken (settled).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class CallScreenshotTest : ScreenshotBase() {

    // The contacts' provider set up on its authority, as ShadowContentResolver's registerProviderInternal asks
    // (Robolectric.buildContentProvider(...).create(authority)); the shadow hands it the queries and the file opens
    // (acquireUnstableProvider), so ContactsContract's photo stream reaches it too.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowContentResolver.java#registerProviderInternal
    @Before
    fun contacts() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CAMERA)
        Robolectric.buildContentProvider(TestContacts::class.java).create(ContactsContract.AUTHORITY)
        // The book read once before any picture: PhoneBook loads on Dispatchers.IO and sets its list on the main
        // looper, which Robolectric runs when it is idled.
        val book: PhoneBook = GlobalContext.get().get()
        book.refresh()
        var tries = 0
        while (book.entries.value.isEmpty() && tries++ < 500) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    // One SIM on 4G for every call picture, as twoG puts its SIM on 2G (twoG keeps its 2G, a Wi-Fi call its Wi-Fi, an
    // encrypted call none); let go after each test.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#twoG
    @Before
    fun oneSim() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        CellWatch.forced.value = Protocol.LTE
    }

    @org.junit.After
    fun oneSimLetGo() {
        CellWatch.forced.value = null
    }

    private val routes = listOf(AudioRoute(AudioRoute.Kind.EARPIECE, "Phone"), AudioRoute(AudioRoute.Kind.SPEAKER, "Speaker"))

    private fun call(
        id: Int,
        phase: CallPhase,
        name: String?,
        number: String,
        connectedAgo: Long? = null,
        canReplyByText: Boolean = false,
        canMerge: Boolean = false,
        outgoing: Boolean = false,
        video: Boolean = false,
        encrypted: Boolean = false,
        postDialWait: String? = null,
        wifi: Boolean = false,
        hd: Boolean = false,
        work: Boolean = false,
        forwarded: Boolean = false,
        canSwap: Boolean = false,
        connectionLabel: String? = null
    ) = CallInfo(
        id = id,
        phase = phase,
        name = name,
        number = number,
        connectedAt = connectedAgo?.let { FIXED_NOW - it } ?: 0L,
        isConference = false,
        canHold = true,
        canMute = true,
        canMerge = canMerge,
        canSwap = canSwap,
        endedReason = null,
        sims = emptyList(),
        canReplyByText = canReplyByText,
        replies = if (canReplyByText) listOf("Can't talk now. What's up?", "I'll call you right back.", "I'll call you later.") else emptyList(),
        outgoing = outgoing,
        video = video,
        encrypted = encrypted,
        postDialWait = postDialWait,
        wifi = wifi,
        hd = hd,
        work = work,
        forwarded = forwarded,
        connectionLabel = connectionLabel
    )

    private fun calls(vararg calls: CallInfo) = CallsState(calls = calls.toList(), route = routes.first(), routes = routes)

    // Every variant of ScreenshotBase (phone and tablet, by day and by night, 200 % and 360 dp), the clock held.
    private fun screen(name: String, state: CallsState, keypad: Boolean = false, window: Boolean = false, tap: () -> Unit = {}) {
        val actions: CallStore = GlobalContext.get().get()
        val body: @Composable () -> Unit = {
            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = actions)
        }
        // The work off the main thread first (the caller's place, the poster's photo), then the tap, then frames laid
        // out one by one, so what arrived and what opened are drawn.
        val interact = {
            settled()
            tap()
            frames()
        }
        capture(name, interact = interact, window = window, held = true, body = body)
        captureEdge(name, interact = interact, window = window, held = true, body = body)
    }

    // The edge pictures alone (200 % and a 360 dp phone), where a long name meets the least room, by Frontr's
    // captureEdge as screen() takes them, the same wait and frames.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    private fun edge(name: String, state: CallsState, keypad: Boolean = false) {
        val actions: CallStore = GlobalContext.get().get()
        captureEdge(name, interact = ::settled, held = true) {
            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = actions)
        }
    }

    // A picture set after another on the same activity is composed at the next frame only, the clock held: its photo
    // and place start loading then. So one frame, the work off the main thread waited for (the photo decoded on
    // Dispatchers.IO and the place worked out on Dispatchers.Default leave no node to wait for: ScreenshotBase's
    // offMainDone), then the frames left of the thirty, the clock where the pictures were recorded, as swapMidpoint
    // waits before its frames. The entry, then its photo, each starts at the frame after the one before it landed, so
    // that frame and wait are taken three times within the thirty.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint
    private fun settled() {
        repeat(3) {
            frames(1)
            offMainDone("The call's photo and place")
        }
        frames(27)
    }

    private fun tap(label: String) = compose.onNodeWithContentDescription(label).performClick()

    // A window of its own (a menu's popup) lays out between frames: with the clock held, waitForIdle lets it measure
    // without moving the clock, as Frontr's FoldersScreenshotTest#menuTravel gives its menu's window frames.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#menuTravel
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    @Test
    fun incoming() = screen("call_incoming", calls(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true)))

    // A work call forwarded to this phone, ringing: BottomRow's work and forward icons inline before the status words,
    // as CallCardPresenter sets isWorkCall and isForwardedNumber.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getInfo
    @Test
    fun incomingWorkForwarded() = screen(
        "call_incoming_work_forwarded",
        calls(call(1, CallPhase.RINGING, JOELLE, JOELLE_NUMBER, canReplyByText = true, work = true, forwarded = true))
    )

    @Test
    fun incomingNumber() = screen("call_incoming_number", calls(call(1, CallPhase.RINGING, null, STRANGER, canReplyByText = true)))

    // A ringing video call (requests.md point 23): Audio only beside Message, LineageOS InCallUI's ANSWER_VIDEO_AS_AUDIO.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/answer/impl/AnswerFragment.java#ANSWER_VIDEO_AS_AUDIO
    @Test
    fun incomingVideo() = screen("call_incoming_video", calls(call(1, CallPhase.RINGING, KENJI, KENJI_NUMBER, canReplyByText = true, video = true)))

    @Test
    fun dialing() = screen("call_dialing", calls(call(1, CallPhase.DIALING, LONGEST, Calls.LONG_NUMBER, outgoing = true)))

    @Test
    fun active() = screen("call_active", calls(call(1, CallPhase.ACTIVE, ARABIC, Calls.ARABIC_NUMBER, connectedAgo = OVER_AN_HOUR)))

    // An active call in HD over Wi-Fi calling (requests.md point 33): LineageOS's bottom row, the HD icon inline before
    // the time, then the top row's Wi-Fi icon and "Wi-Fi calling" in the same line, no capsule; at 200 % and on a 360 dp
    // phone the line wraps whole.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/contactgrid/BottomRow.java#getInfo
    @Test
    fun activeHdWifi() = screen(
        "call_active_hd_wifi",
        calls(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = OVER_AN_HOUR, wifi = true, hd = true))
    )

    // The active call reaching a wait ";" (requests.md point 16): the dialog asks whether to send the digits held back,
    // in a window of its own, so the whole screen is taken, as LineageOS's PostCharDialogFragment shows over its call.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-24.0/java/com/android/incallui/PostCharDialogFragment.java#onCreateDialog
    @Test
    fun postDialWait() = screen(
        "call_post_dial",
        calls(call(1, CallPhase.ACTIVE, ARABIC, Calls.ARABIC_NUMBER, connectedAgo = OVER_AN_HOUR, postDialWait = "1234#")),
        window = true
    )

    @Test
    fun onHold() = screen("call_hold", calls(call(1, CallPhase.HOLDING, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)))

    // The call gone onto 2G (requests.md point 10): its alert over the top of the screen, the face and the name where
    // they are without it, its Turn off 2G pill 48 dp tall. One SIM (Robolectric's ShadowSubscriptionManager), put on 2G
    // as the debug build's DebugNetworkReceiver does (CellWatch.forced), let go after.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowSubscriptionManager.java#setActiveSubscriptionInfos
    @Test
    fun twoG() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        CellWatch.forced.value = Protocol.G2
        try {
            screen("call_2g", calls(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)))
        } finally {
            CellWatch.forced.value = null
        }
    }

    @Test
    fun keypad() = screen("call_keypad", calls(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES)), keypad = true)

    // More opened by a tap: a conference line that swaps and merges leaves Swap out of the grid's six cells (the GSM
    // chooser maps no BUTTON_SWAP), so More takes the last cell; its menu lives in a window of its own.
    @Test
    fun more() = screen(
        "call_more",
        calls(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, canMerge = true, canSwap = true)),
        window = true
    ) {
        tap("More")
    }

    @Test
    fun twoCalls() = screen(
        "call_two",
        calls(
            call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES, canMerge = true),
            call(2, CallPhase.HOLDING, LONGEST, Calls.LONG_NUMBER, connectedAgo = OVER_AN_HOUR)
        )
    )

    // The poster's photo is decoded off the main thread at each picture (settled waits for it).
    @Test
    fun poster() = screen("call_poster", calls(call(1, CallPhase.RINGING, POSTER, POSTER_NUMBER, canReplyByText = true)))

    @Test
    fun video() = screen("call_video", calls(call(1, CallPhase.ACTIVE, KENJI, KENJI_NUMBER, connectedAgo = MINUTES, video = true)))

    // Names whole (requests.md point 12): the tablet's longest name with the keypad open (the compact title), over a
    // video (its top line) and in a conference (a participant's line and its 48 dp hang up circle), never cut, at
    // 200 % and on a 360 dp phone (Frontr's captureEdge).
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    @Test
    fun keypadLongName() = edge("call_keypad_long", calls(call(1, CallPhase.ACTIVE, TABLET_LONGEST, Calls.LONG_NUMBER, connectedAgo = MINUTES)), keypad = true)

    @Test
    fun videoLongName() = edge("call_video_long", calls(call(1, CallPhase.ACTIVE, TABLET_LONGEST, Calls.LONG_NUMBER, connectedAgo = MINUTES, video = true)))

    @Test
    fun conferenceLongName() = edge(
        "call_conference_long",
        calls(
            call(1, CallPhase.ACTIVE, null, "Conference", connectedAgo = MINUTES).copy(
                isConference = true,
                participants = listOf(
                    Participant(11, TABLET_LONGEST, canSplit = true, canHangUp = true),
                    Participant(12, JOELLE, canSplit = true, canHangUp = true)
                )
            )
        )
    )

    // The video controls unfolded, over the messaging app's encrypted line (Effects first).
    @Test
    fun videoOpen() = screen("call_video_open", calls(call(1, CallPhase.ACTIVE, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES, video = true, encrypted = true))) {
        tap("Controls")
    }

    // The effects' menu, opened from the unfolded controls: a window of its own.
    @Test
    fun videoEffects() = screen(
        "call_video_effects",
        calls(call(1, CallPhase.ACTIVE, SOFIA, SOFIA_NUMBER, connectedAgo = MINUTES, video = true, encrypted = true)),
        window = true
    ) {
        tap("Controls")
        frames()
        tap("Effects")
    }

    // The swap from the controls to the keypad, at its midpoint (half of the 90 ms wait and the scheme's effects fade):
    // a fade through has one panel only there, the keys, the pills gone. A frame of its own, the clock held and moved by
    // hand to that time (Compose's mainClock.autoAdvance and advanceTimeBy, as Frontr's FoldersScreenshotTest#menuTravel
    // steps its menu), pictured on a phone by day in DialerSurface's frame, the base's Frame.
    // https://developer.android.com/develop/ui/compose/testing/synchronization
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#menuTravel
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun swapMidpoint() {
        val actions: CallStore = GlobalContext.get().get()
        val state = calls(call(1, CallPhase.ACTIVE, JOELLE, JOELLE_NUMBER, connectedAgo = MINUTES))
        val midpoint = (PanelFadeThroughDelayMillis + MotionScheme.expressive().defaultEffectsSpec<Float>().getDurationMillis()) / 2L
        var keypad by mutableStateOf(false)
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.mainClock.autoAdvance = false
        compose.activity.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = rememberGlassLook(MaterialTheme.colorScheme, true, quiet = true, liquidZones = true)
                    CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                            CallScreen(state = state, keypadOpen = keypad, onKeypad = {}, onAddCall = {}, actions = actions)
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500L)
        Thread.sleep(1000)
        frames()
        compose.onNodeWithContentDescription("Unmuted").assertExists()
        keypad = true
        // The frame that composes the keys (AnimatedContent composes the new panel at once), then the next one, where
        // the transition takes its start time: from there the clock is the swap's own.
        while (compose.onAllNodesWithContentDescription("Hide").fetchSemanticsNodes().isEmpty()) compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(midpoint)
        compose.onRoot().captureRoboImage(
            "src/test/screenshots/call_swap_midpoint_phone_light.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
            )
        )
        compose.onNodeWithContentDescription("Hide").assertExists()
        compose.onAllNodesWithContentDescription("Unmuted").assertCountEquals(0)
    }

    // A saved contact with a photo and a colour chosen in Contacts, no poster: the app's theme and ground, the ground's
    // wash in the colour (point 184), pictured by screen() as active() pictures an active call.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#CallScreenshotTest
    @Test
    fun contactColourGround() = screen("call_contact_colour", calls(call(3, CallPhase.ACTIVE, PICTURED, PICTURED_NUMBER, connectedAgo = MINUTES)))

    // Point 193's person: a photo and no colour chosen, the ground tinted from the picture's colours; active and
    // ringing, and once with Settings' "Glass effects" off.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#CallScreenshotTest
    @Test
    fun pictureTintsGround() = screen("call_picture_tints", calls(call(3, CallPhase.ACTIVE, TINTED, TINTED_NUMBER, connectedAgo = MINUTES)))

    @Test
    fun pictureTintsRinging() = screen("call_picture_tints_incoming", calls(call(1, CallPhase.RINGING, TINTED, TINTED_NUMBER, canReplyByText = true)))

    @Test
    fun pictureTintsGlassOff() {
        val actions: CallStore = GlobalContext.get().get()
        capture("call_picture_tints", plain = true, held = true, interact = ::settled) {
            CallScreen(state = calls(call(3, CallPhase.ACTIVE, TINTED, TINTED_NUMBER, connectedAgo = MINUTES)), keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = actions)
        }
    }

    // A colour chosen in Contacts and no photo: the wash in the colour, as point 184 draws it.
    @Test
    fun chosenColourGround() = screen("call_chosen_colour", calls(call(3, CallPhase.ACTIVE, COLOURED, COLOURED_NUMBER, connectedAgo = MINUTES)))

    // The user's fault (point 193): a contact with a picture and no colour chosen had the app's plain wash. Read on the
    // drawn screen: the ground at its two sides differs from a contact's without a picture, glass on and off, day and
    // night. The frame is swapMidpoint's, the window drawn into a bitmap as Roborazzi draws a view (drawToBitmap).
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#swapMidpoint
    // https://raw.githubusercontent.com/takahirom/roborazzi/main/roborazzi/src/main/java/com/github/takahirom/roborazzi/Roborazzi.kt
    @Test
    fun aPictureTintsTheGroundOnScreen() {
        val actions: CallStore = GlobalContext.get().get()
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.mainClock.autoAdvance = false
        var picture = 0
        fun sides(name: String, number: String, night: Boolean, glass: Boolean): List<Int> {
            val key = picture++
            val state = calls(call(3, CallPhase.ACTIVE, name, number, connectedAgo = MINUTES))
            compose.activity.setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    DialerTheme(darkTheme = night, dynamicColor = false) {
                        val look = rememberGlassLook(MaterialTheme.colorScheme, glass, quiet = true, liquidZones = true)
                        CompositionLocalProvider(LocalGlass provides look, LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                            androidx.compose.runtime.key(key) {
                                Box(Modifier.fillMaxSize().glassGround(look, MaterialTheme.colorScheme.background)) {
                                    CallScreen(state = state, keypadOpen = false, onKeypad = {}, onAddCall = {}, actions = actions)
                                }
                            }
                        }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(500L)
            settled()
            frames()
            val bitmap = compose.activity.window.decorView.drawToBitmap()
            return listOf(bitmap.getPixel(4, (bitmap.height * 0.52f).toInt()), bitmap.getPixel(bitmap.width - 5, (bitmap.height * 0.34f).toInt()))
        }
        listOf(false, true).forEach { night ->
            listOf(true, false).forEach { glass ->
                val plain = sides(JOELLE, JOELLE_NUMBER, night, glass)
                val tinted = sides(TINTED, TINTED_NUMBER, night, glass)
                plain.zip(tinted).forEach { (from, to) ->
                    val far = listOf(android.graphics.Color::red, android.graphics.Color::green, android.graphics.Color::blue)
                        .maxOf { kotlin.math.abs(it(from) - it(to)) }
                    org.junit.Assert.assertTrue(
                        "night=$night glass=$glass: ground ${Integer.toHexString(to)} as without a picture (${Integer.toHexString(from)})",
                        far >= 12
                    )
                }
            }
        }
    }

    /**
     * Android's contacts as a provider of the test: Calls' people, and Valentina with a poster chosen in Contacts
     * (her look row: a colour, the bold style, a little zoom) and her photo, a gradient. It answers the queries
     * PhoneBook, ContactLook and ContactsContract's photo stream make.
     */
    class TestContacts : ContentProvider() {
        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val columns = projection ?: arrayOf(ContactsContract.Data.CONTACT_ID)
            val cursor = MatrixCursor(columns)
            val path = uri.pathSegments
            fun add(person: Person, data1: Any?) = cursor.addRow(columns.map { column ->
                when (column) {
                    ContactsContract.Data.CONTACT_ID, ContactsContract.PhoneLookup._ID -> person.id
                    ContactsContract.Data.DISPLAY_NAME_PRIMARY -> person.name
                    ContactsContract.Data.DATA1 -> data1
                    ContactsContract.Data.PHOTO_URI -> person.photo
                    ContactsContract.Data.STARRED -> 0
                    ContactsContract.Contacts.Photo.PHOTO -> if (person.photo != null) photoOf(person) else null
                    else -> null
                }
            })
            when {
                path == listOf("data", "phones") -> {
                    val tail = selectionArgs?.firstOrNull()?.trimStart('%')
                    people.filter { tail == null || it.digits.endsWith(tail) }.forEach { add(it, it.number) }
                }
                path == listOf("data") -> {
                    val id = if (selection?.contains(ContactsContract.Data.CONTACT_ID) == true) selectionArgs?.firstOrNull()?.toLongOrNull() else null
                    people.filter { it.look != null && (id == null || it.id == id) }.forEach { add(it, it.look) }
                }
                path.firstOrNull() == "phone_lookup" -> {
                    val digits = uri.lastPathSegment.orEmpty().filter(Char::isDigit).takeLast(9)
                    people.filter { digits.isNotEmpty() && it.digits.endsWith(digits) }.forEach { add(it, it.number) }
                }
                path.size == 3 && path[0] == "contacts" && path[2] == ContactsContract.Contacts.Photo.CONTENT_DIRECTORY -> {
                    people.filter { it.id.toString() == path[1] && it.photo != null }.forEach { add(it, null) }
                }
            }
            return cursor
        }

        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
            val path = uri.pathSegments
            val person = people.firstOrNull { path.size == 3 && path[0] == "contacts" && it.id.toString() == path[1] && it.photo != null }
                ?: throw FileNotFoundException(uri.toString())
            val file = File.createTempFile("poster${person.id}", ".png").apply { deleteOnExit(); writeBytes(photoOf(person)) }
            return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    class Person(val id: Long, val name: String, val number: String, val photo: String? = null, val look: String? = null) {
        val digits = number.filter(Char::isDigit)
    }

    companion object {
        private const val MINUTES = 4 * 60_000L + 7_000L
        private const val OVER_AN_HOUR = 3_725_000L

        private const val JOELLE = "Joëlle Martin"
        private const val JOELLE_NUMBER = "+33698765432"
        private const val LONGEST = "Marie-Christine Delacroix-Beaumont de la Tour-d'Auvergne"
        private const val TABLET_LONGEST = "Marie-Christine Delacroix-Beaumont"
        private const val ARABIC = "يوسف بن علي"
        private const val KENJI = "Kenji Watanabe"
        private const val KENJI_NUMBER = "+819012345678"
        private const val SOFIA = "Sofia Rossi"
        private const val SOFIA_NUMBER = "+393331234567"
        private const val POSTER = "Valentina Ivanova"
        private const val POSTER_NUMBER = "+79161234567"
        private const val STRANGER = "+33611223344"

        // Point 184's person: saved, a photo, a colour chosen, no poster chosen.
        private const val PICTURED = "Nadia Benali"
        private const val PICTURED_NUMBER = "+33755501234"
        private const val PICTURED_ID = 9L

        // Point 193's person: saved, a photo, no colour. And one with a colour, no photo.
        private const val TINTED = "Lina Haddad"
        private const val TINTED_NUMBER = "+33755501299"
        private const val TINTED_ID = 10L
        private const val COLOURED = "Karim Saidi"
        private const val COLOURED_NUMBER = "+33755501377"
        private const val COLOURED_ID = 11L

        // Her look row: a purple alone, the rest as ContactLook's defaults, so no poster (posterChosen).
        private val colourLook = """{"color":${0xFF7B1FA2.toInt()},"zoom":1.0,"x":0.5,"y":0.4,"style":"classic"}"""

        // Contacts' look row (ContactLook.parse, version 1): a teal, the bold style, the photo zoomed a little.
        private val posterLook = """{"color":${0xFF00897B.toInt()},"zoom":1.15,"x":0.5,"y":0.45,"style":"bold"}"""

        val people: List<Person> = Calls.people.map { entry ->
            if (entry.number == POSTER_NUMBER) {
                Person(entry.contactId, entry.name, entry.number, photo = "content://com.android.contacts/contacts/${entry.contactId}/display_photo", look = posterLook)
            } else {
                Person(entry.contactId, entry.name, entry.number)
            }
        } + Person(PICTURED_ID, PICTURED, PICTURED_NUMBER, photo = "content://com.android.contacts/contacts/$PICTURED_ID/display_photo", look = colourLook) +
            Person(TINTED_ID, TINTED, TINTED_NUMBER, photo = "content://com.android.contacts/contacts/$TINTED_ID/display_photo") +
            Person(COLOURED_ID, COLOURED, COLOURED_NUMBER, look = colourLook)

        // Point 184's photo: a plain diagonal gradient of two colours, no face, served as the poster's photo is.
        // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/CallScreenshotTest.kt#CallScreenshotTest
        private val twoColours: ByteArray by lazy {
            val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawRect(0f, 0f, 1200f, 1600f, Paint().apply {
                shader = LinearGradient(0f, 0f, 1200f, 1600f, 0xFF7B1FA2.toInt(), 0xFFFF8F00.toInt(), Shader.TileMode.CLAMP)
            })
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }

        fun photoOf(person: Person): ByteArray = if (person.id == PICTURED_ID || person.id == TINTED_ID) twoColours else gradient

        // The poster's photo: a gradient with a soft light, no face, larger than half of every screen pictured.
        val gradient: ByteArray by lazy {
            val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawRect(0f, 0f, 1200f, 1600f, Paint().apply {
                shader = LinearGradient(0f, 0f, 1200f, 1600f, intArrayOf(0xFF0B3D5C.toInt(), 0xFF00897B.toInt(), 0xFFF4B860.toInt()), null, Shader.TileMode.CLAMP)
            })
            canvas.drawCircle(820f, 520f, 640f, Paint().apply {
                shader = RadialGradient(820f, 520f, 640f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            })
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }

        init {
            check(ContactLook.parse(posterLook)?.style == "bold")
        }
    }
}
