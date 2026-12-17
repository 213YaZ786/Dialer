package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.hardware.Sensor
import android.hardware.SensorManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.TextUnit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.CallStore
import com.yaz.dialer.core.call.DialerInCallService
import com.yaz.dialer.core.call.FlipToSilence
import com.yaz.dialer.core.call.Screening
import com.yaz.dialer.core.call.Verdict
import com.yaz.dialer.core.update.StoreLink
import com.yaz.dialer.data.settings.AnnounceMode
import com.yaz.dialer.data.settings.BlockedPrefix
import com.yaz.dialer.data.settings.PrefixAction
import com.yaz.dialer.data.settings.PrefixStore
import com.yaz.dialer.data.settings.ThemeMode
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.feature.settings.SettingsViewModel
import com.yaz.dialer.hideWhenAsked
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.ui.glass.GlassLook
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.theme.DialerSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowCall
import org.robolectric.shadows.ShadowCallScreeningService
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowVibrator
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/**
 * Every setting of Dialer turned one way, then the other, and its effect read in the real code that reads it
 * (requests.md point 6: "a feature only if it can be turned off; every setting tested both ways"), as Contacts'
 * SettingsBothWaysTest does for its own (requests.md point 10 there): the stores from ScreenshotBase's Koin, changed in
 * between, and what the app then does read back.
 * Screening: the app's CallScreeningService answering an incoming call, read through Robolectric's
 * ShadowCallScreeningService and built with its CallDetailsBuilder
 * (https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowCallScreeningService.java,
 * https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/CallDetailsBuilder.java);
 * the presentation and the STIR/SHAKEN status, which the builder does not set, through ReflectionHelpers. Android's
 * contacts provider is not on the JVM, so a stand-in under its authority knows one saved number, as Robolectric's
 * guide registers a provider (Robolectric.setupContentProvider).
 * Ringing: the app's InCallService bound with a Telecom call made by its hidden constructor and moved by ShadowCall
 * (setDetails, triggerDetailsChanged), the accelerometer and its events from ShadowSensor and SensorEventBuilder, the
 * speech from ShadowTextToSpeech, the headset from AudioDeviceInfoBuilder, the buzz from ShadowVibrator.
 * The app's frame and Settings drawn as Frontr's SettingsScreenshotTest taps a node found by its text
 * (https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt).
 * The Updates choice's three values are the update kit's own tests (core/update): here only when it shows.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class, sdk = [36])
class SettingsBothWaysTest : ScreenshotBase() {

    @Before
    fun phone() {
        RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
    }

    private val context: Context get() = compose.activity.applicationContext

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // ---- Screening ----

    /** Knows one saved number, a sales range number the user kept: Android's PhoneLookup and Phone rows for it. */
    class StandInContacts : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val columns = projection ?: arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME)
            val asked = (selectionArgs?.firstOrNull() ?: uri.lastPathSegment).orEmpty().filter(Char::isDigit)
            val saved = SAVED.filter(Char::isDigit)
            return MatrixCursor(columns).apply {
                if (asked.length >= 9 && saved.endsWith(asked.takeLast(9))) addRow(columns.map { if (it == ContactsContract.PhoneLookup.STARRED) "0" else SAVED_NAME }.toTypedArray())
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    private fun contacts() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_CONTACTS)
        Robolectric.setupContentProvider(StandInContacts::class.java, ContactsContract.AUTHORITY)
    }

    /** An incoming call as Telecom hands it to the screening service. */
    private fun incoming(number: String?, faked: Boolean = false): Call.Details {
        val builder = CallDetailsBuilder.newBuilder().setCallDirection(Call.Details.DIRECTION_INCOMING).setState(Call.STATE_RINGING)
        if (number != null) builder.setHandle(Uri.fromParts("tel", number, null))
        val details = builder.build()
        ReflectionHelpers.setField(details, "mHandlePresentation", if (number != null) TelecomManager.PRESENTATION_ALLOWED else TelecomManager.PRESENTATION_RESTRICTED)
        ReflectionHelpers.setField(
            details, "mCallerNumberVerificationStatus",
            if (faked) Connection.VERIFICATION_STATUS_FAILED else Connection.VERIFICATION_STATUS_NOT_VERIFIED
        )
        return details
    }

    /** What Screening answers, a French network so the sales ranges apply. */
    private fun screen(number: String?, faked: Boolean = false): Verdict {
        val service = Robolectric.buildService(Screening::class.java).create().get()
        shadowOf(service.getSystemService(TelephonyManager::class.java)).setNetworkCountryIso("fr")
        service.onScreenCall(incoming(number, faked))
        val response = Shadow.extract<ShadowCallScreeningService>(service).lastRespondToCallInput.get().callResponse
        return when {
            response.rejectCall && response.disallowCall -> Verdict.REJECT
            response.silenceCall -> Verdict.SILENCE
            else -> Verdict.ALLOW
        }
    }

    // On: a number not in the contacts rings without sound, a saved one rings; off: both ring.
    @Test
    fun silenceUnknown() {
        contacts()
        settings.update { it.copy(silenceUnknown = true) }
        assertEquals(Verdict.SILENCE, screen(UNKNOWN))
        assertEquals(Verdict.ALLOW, screen(SAVED))
        settings.update { it.copy(silenceUnknown = false) }
        assertEquals(Verdict.ALLOW, screen(UNKNOWN))
        assertEquals(Verdict.ALLOW, screen(SAVED))
    }

    // On: a number the network found faked is turned away; off: it rings.
    @Test
    fun blockSpoofed() {
        contacts()
        settings.update { it.copy(blockSpoofed = true) }
        assertEquals(Verdict.REJECT, screen(UNKNOWN, faked = true))
        assertEquals(Verdict.ALLOW, screen(UNKNOWN))
        settings.update { it.copy(blockSpoofed = false) }
        assertEquals(Verdict.ALLOW, screen(UNKNOWN, faked = true))
    }

    // On: a hidden number is turned away; off: it rings.
    @Test
    fun blockHidden() {
        contacts()
        settings.update { it.copy(blockHidden = true) }
        assertEquals(Verdict.REJECT, screen(null))
        assertEquals(Verdict.ALLOW, screen(UNKNOWN))
        settings.update { it.copy(blockHidden = false) }
        assertEquals(Verdict.ALLOW, screen(null))
    }

    // On: a number of a French sales range is turned away, the same range saved in the contacts rings, and a number
    // said to be no sales call (Not sales calls) rings until taken off that list; off: the range rings.
    @Test
    fun blockSalesCalls() {
        contacts()
        settings.update { it.copy(blockSalesCalls = true, salesAllowed = emptySet()) }
        assertEquals(Verdict.REJECT, screen(SALES))
        assertEquals(Verdict.ALLOW, screen(SAVED))
        settings.update { it.copy(salesAllowed = setOf(SALES)) }
        assertEquals(Verdict.ALLOW, screen(SALES))
        settings.update { it.copy(salesAllowed = emptySet()) }
        assertEquals(Verdict.REJECT, screen(SALES))
        settings.update { it.copy(blockSalesCalls = false) }
        assertEquals(Verdict.ALLOW, screen(SALES))
        assertEquals(Verdict.ALLOW, screen(SAVED))
    }

    // A prefix added from Settings blocks, or silences, a number starting so; a saved number starting so still rings;
    // removed, the number rings again.
    @Test
    fun blockedPrefixes() {
        contacts()
        val prefixes: PrefixStore = GlobalContext.get().get()
        val viewModel = SettingsViewModel(settings, prefixes)
        assertEquals(Verdict.ALLOW, screen(PREFIXED))
        viewModel.addPrefix(BlockedPrefix("+3328103", "02 81 03", PrefixAction.BLOCK))
        assertEquals(Verdict.REJECT, screen(PREFIXED))
        viewModel.addPrefix(BlockedPrefix("+3316212", "01 62 12", PrefixAction.BLOCK))
        settings.update { it.copy(blockSalesCalls = false) }
        assertEquals(Verdict.ALLOW, screen(SAVED))
        viewModel.removePrefix("+3316212")
        viewModel.addPrefix(BlockedPrefix("+3328103", "02 81 03", PrefixAction.SILENCE))
        assertEquals(Verdict.SILENCE, screen(PREFIXED))
        viewModel.removePrefix("+3328103")
        assertEquals(Verdict.ALLOW, screen(PREFIXED))
    }

    // ---- Ringing and answering ----

    private var calls = 0

    /** A Telecom call: its hidden constructor (Phone, id, InCallAdapter, package, target SDK), then its details. */
    private fun telecomCall(details: Call.Details): Call {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call${calls++}", null, context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details)
        return call
    }

    private fun ringing(name: String? = SAVED_NAME): Call {
        val builder = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_INCOMING)
            .setState(Call.STATE_RINGING)
            .setHandle(Uri.fromParts("tel", UNKNOWN, null))
        if (name != null) builder.setContactDisplayName(name)
        val details = builder.build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        return telecomCall(details)
    }

    private fun outgoing(state: Int): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(state)
            .setHandle(Uri.fromParts("tel", UNKNOWN, null))
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", TelecomManager.PRESENTATION_ALLOWED)
        return details
    }

    // On: while a call rings the phone listens for being turned face down, and the turn silences it; off: nothing listens.
    @Test
    fun flipToSilence() {
        val controller = Robolectric.buildService(DialerInCallService::class.java).create()
        val service = controller.get()
        val sensors = shadowOf(service.getSystemService(SensorManager::class.java))
        val gravity = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        sensors.addSensor(gravity)
        val store: CallStore = GlobalContext.get().get()
        try {
            settings.update { it.copy(flipToSilence = true) }
            val first = ringing()
            service.onCallAdded(first)
            idle()
            assertTrue(sensors.listeners.any { it is FlipToSilence })
            // Face up, then face down held past the moment the code waits for.
            sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(gravity).setValues(floatArrayOf(0f, 0f, 9.8f)).build())
            sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(gravity).setValues(floatArrayOf(0f, 0f, -9.8f)).build())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(gravity).setValues(floatArrayOf(0f, 0f, -9.8f)).build())
            idle()
            assertTrue(store.silenced.value)
            assertFalse(sensors.listeners.any { it is FlipToSilence })
            service.onCallRemoved(first)
            idle()

            settings.update { it.copy(flipToSilence = false) }
            val second = ringing()
            service.onCallAdded(second)
            idle()
            assertFalse(store.silenced.value)
            assertFalse(sensors.listeners.any { it is FlipToSilence })
            service.onCallRemoved(second)
            idle()
        } finally {
            controller.destroy()
        }
    }

    // Off: nothing is read out; with headphones only: read out with a headset, not without; always: read out.
    @Test
    fun announce() {
        val controller = Robolectric.buildService(DialerInCallService::class.java).create()
        val service = controller.get()
        val audio = shadowOf(service.getSystemService(AudioManager::class.java))
        val headset = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADSET).build()
        fun ring(): Call = ringing().also {
            service.onCallAdded(it)
            idle()
        }
        fun end(call: Call) {
            service.onCallRemoved(call)
            idle()
        }
        try {
            settings.update { it.copy(announce = AnnounceMode.OFF) }
            end(ring())
            assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())

            settings.update { it.copy(announce = AnnounceMode.HEADPHONES) }
            audio.setOutputDevices(emptyList())
            end(ring())
            assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())

            audio.setOutputDevices(listOf(headset))
            val heard = ring()
            val engine = ShadowTextToSpeech.getLastTextToSpeechInstance()
            assertNotNull(engine)
            val speech = shadowOf(engine)
            speech.onInitListener.onInit(TextToSpeech.SUCCESS)
            assertEquals(SAVED_NAME, speech.lastSpokenText)
            end(heard)

            speech.clearLastSpokenText()
            audio.setOutputDevices(emptyList())
            end(ring())
            assertNull(speech.lastSpokenText)

            settings.update { it.copy(announce = AnnounceMode.ALWAYS) }
            end(ring())
            assertEquals(SAVED_NAME, speech.lastSpokenText)

            speech.clearLastSpokenText()
            settings.update { it.copy(announce = AnnounceMode.OFF) }
            end(ring())
            assertNull(speech.lastSpokenText)
        } finally {
            controller.destroy()
        }
    }

    // The effects the last vibration played: ShadowSystemVibrator keeps a VibrationAttributes vibration's segments in
    // ShadowVibrator's vibrationEffectSegments, a waveform being its steps.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowSystemVibrator.java
    private fun buzzes(): MutableList<Any> = ReflectionHelpers.getStaticField(ShadowVibrator::class.java, "vibrationEffectSegments")

    // On: when the person called picks up, InCallVibrationHandler's 100 ms, a 200 ms pause (requests.md point 24, its
    // KEY_VIBRATE_OUTGOING); off: none.
    @Test
    fun vibrateOnAnswer() {
        val store: CallStore = GlobalContext.get().get()
        fun answered(): List<Long>? {
            buzzes().clear()
            val call = telecomCall(outgoing(Call.STATE_DIALING))
            store.add(call)
            idle()
            val active = outgoing(Call.STATE_ACTIVE)
            // Connected now on the app's clock (its instrumented System.currentTimeMillis is ShadowSystem's).
            ReflectionHelpers.setField(active, "mConnectTimeMillis", org.robolectric.shadows.ShadowSystem.currentTimeMillis())
            Shadow.extract<ShadowCall>(call).setDetails(active)
            Shadow.extract<ShadowCall>(call).triggerDetailsChanged(active)
            idle()
            store.remove(call)
            idle()
            return buzzes().map { ReflectionHelpers.callInstanceMethod<Long>(it, "getDuration") }.takeIf { it.isNotEmpty() }
        }
        settings.update { it.copy(vibrateOnAnswer = true) }
        assertEquals(listOf(0L, 100L, 200L, 0L), answered())
        settings.update { it.copy(vibrateOnAnswer = false) }
        assertNull(answered())
        settings.update { it.copy(vibrateOnAnswer = true) }
        assertEquals(listOf(0L, 100L, 200L, 0L), answered())
    }

    // ---- Privacy ----

    /** Records what the app asks of the recent apps screen. */
    class RecentsActivity : ComponentActivity() {
        val asked = mutableListOf<Boolean>()
        override fun setRecentsScreenshotEnabled(enabled: Boolean) {
            asked += enabled
        }
    }

    // On: the recent apps screen gets no picture of the app; off: it does.
    @Test
    fun hideInRecents() {
        val activity = Robolectric.buildActivity(RecentsActivity::class.java).setup().get()
        settings.update { it.copy(hideInRecents = true) }
        hideWhenAsked(activity, settings)
        idle()
        assertEquals(false, activity.asked.last())
        settings.update { it.copy(hideInRecents = false) }
        idle()
        assertEquals(true, activity.asked.last())
        settings.update { it.copy(hideInRecents = true) }
        idle()
        assertEquals(false, activity.asked.last())
    }

    // ---- Appearance ----

    private class Seen(
        var scheme: ColorScheme? = null,
        var glass: GlassLook? = null,
        var body: TextUnit = TextUnit.Unspecified,
        var custom: com.yaz.dialer.ui.theme.CustomColors? = null,
        var leftHanded: Boolean? = null
    )

    // The app's own frame, DialerSurface, as MainActivity and CallActivity draw every window in it.
    private fun surface(): Seen {
        val seen = Seen()
        compose.activity.setContent {
            with(compose.activity) {
                DialerSurface {
                    val scheme = MaterialTheme.colorScheme
                    val glass = LocalGlass.current
                    val body = MaterialTheme.typography.bodyLarge.fontSize
                    val custom = com.yaz.dialer.ui.theme.customColors()
                    val leftHanded = com.yaz.dialer.ui.component.LocalLeftHanded.current
                    SideEffect {
                        seen.scheme = scheme
                        seen.glass = glass
                        seen.body = body
                        seen.custom = custom
                        seen.leftHanded = leftHanded
                    }
                }
            }
        }
        compose.waitForIdle()
        return seen
    }

    private fun change(transform: (com.yaz.dialer.data.settings.Settings) -> com.yaz.dialer.data.settings.Settings) {
        settings.update(transform)
        compose.waitForIdle()
    }

    // Light gives a light ground, Dark a dark one, whatever the system.
    @Test
    fun themeMode() {
        val seen = surface()
        change { it.copy(themeMode = ThemeMode.LIGHT) }
        assertTrue(seen.scheme!!.background.luminance() > 0.5f)
        change { it.copy(themeMode = ThemeMode.DARK) }
        assertTrue(seen.scheme!!.background.luminance() < 0.5f)
        change { it.copy(themeMode = ThemeMode.LIGHT) }
        assertTrue(seen.scheme!!.background.luminance() > 0.5f)
    }

    // At night the ground turns black, and back; by day it changes nothing.
    @Test
    fun pureBlack() {
        val seen = surface()
        change { it.copy(themeMode = ThemeMode.DARK, pureBlack = true) }
        assertEquals(Color.Black, seen.scheme!!.background)
        change { it.copy(pureBlack = false) }
        assertNotEquals(Color.Black, seen.scheme!!.background)
        change { it.copy(themeMode = ThemeMode.LIGHT, pureBlack = true) }
        assertNotEquals(Color.Black, seen.scheme!!.background)
    }

    // Off: no glass look reaches the controls, so they draw Material's own; on: back.
    @Test
    fun glass() {
        val seen = surface()
        change { it.copy(glass = false) }
        assertNull(seen.glass)
        change { it.copy(glass = true) }
        assertNotNull(seen.glass)
    }

    // On: Answer in the theme's primary roles, Hang up in its error roles, tints and fills alike; off: green and red back.
    // As the glass test above reads what the surface gives.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBothWaysTest.kt#glass
    @Test
    fun materialCallButtons() {
        val seen = surface()
        change { it.copy(materialCallButtons = true) }
        assertEquals(seen.scheme!!.primary, seen.custom!!.answer.accent)
        assertEquals(seen.scheme!!.primary, seen.custom!!.answerFill.accent)
        assertEquals(seen.scheme!!.onPrimary, seen.custom!!.answerFill.onAccent)
        assertEquals(seen.scheme!!.error, seen.custom!!.hangUp.accent)
        assertEquals(seen.scheme!!.error, seen.custom!!.hangUpFill.accent)
        assertEquals(seen.scheme!!.onError, seen.custom!!.hangUpFill.onAccent)
        change { it.copy(materialCallButtons = false) }
        assertNotEquals(seen.scheme!!.primary, seen.custom!!.answerFill.accent)
        assertNotEquals(seen.scheme!!.error, seen.custom!!.hangUpFill.accent)
        val green = com.yaz.dialer.ui.theme.getColorRoles(0xFF1E8E3E.toInt(), isLightTheme = true)
        val red = com.yaz.dialer.ui.theme.getColorRoles(0xFFC5221F.toInt(), isLightTheme = true)
        assertEquals(green.accent, seen.custom!!.answerFill.accent)
        assertEquals(red.accent, seen.custom!!.hangUpFill.accent)
    }

    // Off by default; on: the surface gives Left-handed to every screen, its side START; off: END back.
    // As the materialCallButtons test above reads what the surface gives.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBothWaysTest.kt#materialCallButtons
    @Test
    fun leftHanded() {
        val seen = surface()
        assertEquals(false, seen.leftHanded)
        change { it.copy(leftHanded = true) }
        assertEquals(true, seen.leftHanded)
        assertEquals(com.yaz.dialer.ui.component.OneHandedMode.START, settings.current.oneHandedMode)
        change { it.copy(leftHanded = false) }
        assertEquals(false, seen.leftHanded)
        assertEquals(com.yaz.dialer.ui.component.OneHandedMode.END, settings.current.oneHandedMode)
    }

    // Every text style grows by the step chosen, and comes back.
    @Test
    fun textScale() {
        val seen = surface()
        change { it.copy(textScale = 1f) }
        val normal = seen.body.value
        change { it.copy(textScale = 1.3f) }
        assertEquals(normal * 1.3f, seen.body.value, 0.01f)
        change { it.copy(textScale = 1f) }
        assertEquals(normal, seen.body.value, 0.01f)
    }

    // ---- About: updates ----

    private fun settingsAbout() {
        compose.activity.setContent {
            with(compose.activity) { DialerSurface { ReadableScroll { SettingsScreen(onBack = {}) } } }
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("About").onFirst().performClick()
        compose.waitForIdle()
    }

    private fun tile(name: String): Boolean = compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes().isNotEmpty()

    // Without Store the app updates itself: no "Update by itself", the Updates choice shown.
    @Test
    fun updatesWithoutStore() {
        settingsAbout()
        assertFalse(StoreLink.present(context))
        assertFalse(tile("Update by itself"))
        assertTrue(tile("Updates"))
    }

    // With Store (ours, holding its door): "Update by itself" shown and off, Store updating the app, no Updates choice;
    // turned on, the app updates itself and the Updates choice comes back; turned off, it goes again.
    @Test
    @Config(shadows = [SignedStore::class])
    fun updateByItself() {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = STORE })
        shadowOf(compose.activity.application).grantPermissions("$STORE.permission.DOOR")
        settingsAbout()
        assertTrue(StoreLink.present(context))
        assertTrue(tile("Update by itself"))
        assertFalse(tile("Updates"))
        assertTrue(StoreLink.viaStore(context))
        compose.onAllNodesWithContentDescription("Update by itself").onFirst().performClick()
        compose.waitForIdle()
        assertTrue(tile("Updates"))
        assertFalse(StoreLink.viaStore(context))
        compose.onAllNodesWithContentDescription("Update by itself").onFirst().performClick()
        compose.waitForIdle()
        assertFalse(tile("Updates"))
        assertTrue(StoreLink.viaStore(context))
    }

    /**
     * Robolectric's package manager has no hasSigningCertificate: Store's package answers with our certificate, as
     * Android does for Store signed with our key. A shadow added as Robolectric's guide extends one
     * (https://robolectric.org/extending/).
     */
    @Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
    class SignedStore : ShadowApplicationPackageManager() {
        @Implementation
        fun hasSigningCertificate(packageName: String, certificate: ByteArray, type: Int): Boolean =
            packageName == STORE && type == PackageManager.CERT_INPUT_SHA256 && certificate.contentEquals(StoreLink.certificate())
    }

    private companion object {
        const val STORE = "com.yaz.store"
        // A French mobile in no contact.
        const val UNKNOWN = "+33698765432"
        // One of ARCEP's ranges for sales calls starts 01 62 (SalesCallsTest).
        const val SALES = "+33162123456"
        // The same range, saved in the contacts, and the name a ringing call shows.
        const val SAVED = "+33162123457"
        const val SAVED_NAME = "Joëlle Martin"
        // Starts 02 81 03, no sales range.
        const val PREFIXED = "+33281031234"
    }
}
