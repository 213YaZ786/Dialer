package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.UserManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.InCallService
import android.telecom.TelecomManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.yaz.dialer.core.call.Dialing
import com.yaz.dialer.core.call.EmergencyCallUtil
import com.yaz.dialer.core.call.Screening
import com.yaz.dialer.core.call.ScreeningPrefs
import com.yaz.dialer.core.call.SystemCallScreen
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.MainTabs
import com.yaz.dialer.navigation.ReadableScroll
import com.yaz.dialer.navigation.TopDestination
import com.yaz.dialer.ui.component.LocalLeftHanded
import com.yaz.dialer.ui.glass.LocalGlass
import com.yaz.dialer.ui.glass.glassGround
import com.yaz.dialer.ui.glass.rememberGlassLook
import com.yaz.dialer.ui.theme.DialerSurface
import com.yaz.dialer.ui.theme.DialerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCallScreeningService

/**
 * Requests.md points 166 and 173, each behaviour proved on the app's own code drawn as SettingsBehaviourTest and
 * ListsBehaviourTest draw it: Android's own Phone app turned off is found as Telecom finds it (InCallController's
 * getInCallServiceComponents and isServiceEnabled); Settings warns and opens that app's page; the tabs ask once, Not now
 * kept for good; an emergency number placed is recorded and, the screen missing, noticed after the call is placed;
 * Screening lets every call through for two days after an emergency call (InCallPresenter#onCallAdded), before the
 * first unlock too. The system dialer is a package added to Robolectric's package manager with an InCallService, as
 * SettingsScreenshotTest adds Telecom's activity.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBehaviourTest.kt#SettingsBehaviourTest
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ListsBehaviourTest.kt#firstFrame
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class EmergencyBehaviourTest : ScreenshotBase() {

    // ScreenshotBase's phone.
    private val PHONE = "w411dp-h914dp-420dpi"
    private val dialerPackage = "com.android.dialer"
    private val inCallUi = ComponentName(dialerPackage, "com.android.incallui.InCallServiceImpl")
    private var now = FIXED_NOW

    @Before
    fun clean() {
        SystemCallScreen.clearNotice()
        EmergencyCallUtil.currentTimeMillis = { now }
    }

    @After
    fun restore() {
        SystemCallScreen.clearNotice()
        EmergencyCallUtil.currentTimeMillis = { System.currentTimeMillis() }
    }

    private val context get() = compose.activity

    /** The phone's own Phone app, with its InCallService when [service]. */
    private fun systemDialer(service: Boolean = true) {
        shadowOf(context.getSystemService(TelecomManager::class.java)).setSystemDialerPackage(dialerPackage)
        val packages = shadowOf(context.packageManager)
        packages.installPackage(PackageInfo().apply {
            packageName = dialerPackage
            applicationInfo = ApplicationInfo().apply { packageName = dialerPackage; enabled = true }
        })
        if (service) {
            packages.addServiceIfNotPresent(inCallUi)
            packages.addIntentFilterForService(inCallUi, IntentFilter(InCallService.SERVICE_INTERFACE))
        }
    }

    /** The user turned the Phone app off, as Android's app page does (the whole package disabled by the user). */
    private fun dialerTurnedOff() {
        systemDialer()
        context.packageManager.setApplicationEnabledSetting(dialerPackage, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0)
    }

    // ---- 166. The lookup Telecom makes ----

    @Test
    fun missing_falseWhenTheServiceIsOn() {
        systemDialer()
        assertFalse(SystemCallScreen.missing(context))
    }

    @Test
    fun missing_trueWhenThePackageIsTurnedOff() {
        dialerTurnedOff()
        assertTrue(SystemCallScreen.missing(context))
    }

    @Test
    fun missing_trueWhenTheServiceIsTurnedOff() {
        systemDialer()
        context.packageManager.setComponentEnabledSetting(inCallUi, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, 0)
        assertTrue(SystemCallScreen.missing(context))
    }

    @Test
    fun missing_falseWithNoSystemDialerOrNothingFound() {
        assertFalse("no system dialer", SystemCallScreen.missing(context))
        systemDialer(service = false)
        assertFalse("nothing found", SystemCallScreen.missing(context))
    }

    @Test
    fun missing_falseWhenDialerIsTheSystemDialer() {
        shadowOf(context.getSystemService(TelecomManager::class.java)).setSystemDialerPackage(context.packageName)
        assertFalse(SystemCallScreen.missing(context))
    }

    // ---- 166. Settings ----

    private fun settingsPage() {
        RuntimeEnvironment.setQualifiers(PHONE)
        context.setContent { with(context) { DialerSurface { ReadableScroll { SettingsScreen(onBack = {}) } } } }
        compose.waitForIdle()
    }

    @Test
    fun settingsWarnsAndOpensThePhoneAppsPage() {
        dialerTurnedOff()
        settingsPage()
        compose.onAllNodesWithText("An emergency call would show no screen").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Turn on Android's Phone app").performClick()
        compose.waitForIdle()
        val page = shadowOf(context).nextStartedActivity
        assertNotNull("Android's page opened", page)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals(Uri.parse("package:$dialerPackage"), page.data)
    }

    @Test
    fun settingsSaysNothingOnAHealthyPhone() {
        systemDialer()
        settingsPage()
        compose.onAllNodesWithText("An emergency call would show no screen").assertCountEquals(0)
    }

    // ---- 166. The tabs' dialog ----

    private fun tabs() {
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.FAVORITES.ordinal) }
        RuntimeEnvironment.setQualifiers(PHONE)
        // A key per drawing, as ScreenshotBase's Frame keys each picture: setContent on the same activity keeps the
        // composition, so each drawing is a fresh opening (nothing remembered but what the app stores).
        val opening = openings++
        context.setContent {
            with(context) {
                DialerSurface {
                    key(opening) {
                        MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = emptyList(), contacts = emptyList())
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private var openings = 0

    private val askTitle = "An emergency call would show no screen"

    @Test
    fun tabsAskOnce_notNowIsKept() {
        dialerTurnedOff()
        tabs()
        compose.onNodeWithText(askTitle).assertIsDisplayed()
        compose.onNodeWithText("Android shows it in its own Phone app, which is turned off.").assertIsDisplayed()
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(askTitle).assertCountEquals(0)
        // Drawn again, as after the activity is recreated: Not now holds.
        tabs()
        compose.onAllNodesWithText(askTitle).assertCountEquals(0)
    }

    @Test
    fun tabsTurnOn_opensThePageAndAsksAgainNextTime() {
        dialerTurnedOff()
        tabs()
        compose.onNodeWithText("Turn on").performClick()
        compose.waitForIdle()
        assertEquals(Uri.parse("package:$dialerPackage"), shadowOf(context).nextStartedActivity?.data)
        compose.onAllNodesWithText(askTitle).assertCountEquals(0)
        tabs()
        compose.onNodeWithText(askTitle).assertIsDisplayed()
    }

    @Test
    fun tabsNeverAskOnAHealthyPhone() {
        systemDialer()
        tabs()
        compose.onAllNodesWithText(askTitle).assertCountEquals(0)
    }

    // ---- 166 and 173. An emergency number placed ----

    private fun outgoing() = shadowOf(context.getSystemService(TelecomManager::class.java)).allOutgoingCalls

    @Test
    fun anEmergencyCallWithTheScreenMissing_isPlacedThenNoticed() {
        shadowOf(context.application).grantPermissions(Manifest.permission.CALL_PHONE)
        dialerTurnedOff()
        assertTrue(Dialing.call(context, "112"))
        assertEquals("112", outgoing().single().address.schemeSpecificPart)
        assertTrue(SystemCallScreen.notice.value)
        assertEquals(now, EmergencyCallUtil.getLastEmergencyCallTimeMillis(context))
    }

    @Test
    fun anOrdinaryNumber_noNoticeNoRecord() {
        shadowOf(context.application).grantPermissions(Manifest.permission.CALL_PHONE)
        dialerTurnedOff()
        assertTrue(Dialing.call(context, "0612345678"))
        assertEquals(1, outgoing().size)
        assertFalse(SystemCallScreen.notice.value)
        assertEquals(0L, EmergencyCallUtil.getLastEmergencyCallTimeMillis(context))
    }

    @Test
    fun anEmergencyCallOnAHealthyPhone_recordedNoNotice() {
        shadowOf(context.application).grantPermissions(Manifest.permission.CALL_PHONE)
        systemDialer()
        assertTrue(Dialing.call(context, "112"))
        assertFalse(SystemCallScreen.notice.value)
        assertEquals(now, EmergencyCallUtil.getLastEmergencyCallTimeMillis(context))
    }

    // The notice turned into a dialog by the app's root, over every route; Close clears it, Turn on opens the page.
    // Drawn and tapped as SettingsBehaviourTest draws its page and taps a node found by its text.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/SettingsBehaviourTest.kt#SettingsBehaviourTest
    @Test
    fun theRootShowsTheNotice_closeClearsIt() {
        dialerTurnedOff()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true) }
        RuntimeEnvironment.setQualifiers(PHONE)
        context.setContent { with(context) { DialerSurface { com.yaz.dialer.navigation.DialerApp() } } }
        compose.waitForIdle()
        // The tabs' own dialog answered first, so only the notice is in front.
        compose.onNodeWithText("Not now").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("No call screen").assertCountEquals(0)
        SystemCallScreen.setNotice()
        compose.waitForIdle()
        compose.onNodeWithText("No call screen").assertIsDisplayed()
        compose.onNodeWithText("Android shows an emergency call in its own Phone app, which is turned off.").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
        assertFalse(SystemCallScreen.notice.value)
        compose.onAllNodesWithText("No call screen").assertCountEquals(0)
        SystemCallScreen.setNotice()
        compose.waitForIdle()
        compose.onNodeWithText("Turn on").performClick()
        compose.waitForIdle()
        assertFalse(SystemCallScreen.notice.value)
        assertEquals(Uri.parse("package:$dialerPackage"), shadowOf(context).nextStartedActivity?.data)
    }

    // ---- 173. An emergency call's end recorded where the model records it (InCallPresenter#onDisconnect) ----

    // A Telecom call ended, as PostCallTest's ended makes it: Call's hidden constructor over a stand-in InCallAdapter,
    // CallStore's callback told the call disconnected.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/PostCallTest.kt#ended
    private fun ended(to: String) {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = java.lang.reflect.Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.get(0)
                "toString" -> "IInCallAdapter"
                else -> null
            }
        }
        val adapter = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder).apply { isAccessible = true }.newInstance(telecom)
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", adapter, context.packageName, 36) as Call
        fun details(state: Int) = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_OUTGOING)
            .setState(state)
            .setHandle(Uri.fromParts("tel", to, null))
            .setConnectTimeMillis(now - 10_000)
            .build()
        Shadow.extract<org.robolectric.shadows.ShadowCall>(call).setDetails(details(Call.STATE_ACTIVE))
        val store = com.yaz.dialer.core.call.CallStore(
            context, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate),
            settings
        )
        store.add(call)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        Shadow.extract<org.robolectric.shadows.ShadowCall>(call).setDetails(details(Call.STATE_DISCONNECTED))
        org.robolectric.util.ReflectionHelpers.getField<HashMap<Int, Call.Callback>>(store, "callbacks")
            .values.single().onStateChanged(call, Call.STATE_DISCONNECTED)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun anEmergencyCallEnded_isRecorded_anOrdinaryOneIsNot() {
        ended("0612345678")
        assertEquals(0L, EmergencyCallUtil.getLastEmergencyCallTimeMillis(context))
        ended("112")
        assertEquals(now, EmergencyCallUtil.getLastEmergencyCallTimeMillis(context))
    }

    // ---- 173. Screening pauses for two days ----

    private fun hiddenCall(): Call.Details = CallDetailsBuilder.newBuilder()
        .setCallDirection(Call.Details.DIRECTION_INCOMING)
        .setState(Call.STATE_RINGING)
        .setHandle(null)
        .build()

    private fun screen(): CallScreeningService.CallResponse {
        val service = Robolectric.buildService(Screening::class.java).create().get()
        service.onScreenCall(hiddenCall())
        val shadow = Shadow.extract<ShadowCallScreeningService>(service)
        return shadow.lastRespondToCallInput.get().callResponse
    }

    private fun assertScreened(rejected: Boolean) {
        val response = screen()
        assertEquals(rejected, response.disallowCall)
        assertEquals(rejected, response.rejectCall)
    }

    @Test
    fun aHiddenCaller_rejected_thenAllowedForTwoDaysAfterAnEmergencyCall() {
        settings.update { it.copy(blockHidden = true) }
        assertScreened(rejected = true)
        EmergencyCallUtil.recordLastEmergencyCallTime(context)
        now += EmergencyCallUtil.RECENT_EMERGENCY_CALL_THRESHOLD_MS - 1
        assertScreened(rejected = false)
        now += 2
        assertScreened(rejected = true)
    }

    @Test
    fun beforeTheFirstUnlock_theDeviceProtectedTimeIsRead() {
        shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(false)
        ScreeningPrefs.keep(context, ScreeningPrefs(blockHidden = true))
        assertScreened(rejected = true)
        EmergencyCallUtil.recordLastEmergencyCallTime(context)
        assertScreened(rejected = false)
        now += EmergencyCallUtil.RECENT_EMERGENCY_CALL_THRESHOLD_MS + 1
        assertScreened(rejected = true)
    }

    // ---- Pictures: phone, light and dark ----

    private val options = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    // ListsBehaviourTest's firstFrame, by day and by night.
    private fun frame(night: Boolean, body: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(PHONE)
        context.setContent {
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
        compose.waitForIdle()
    }

    @Test
    fun settingsWarningPictures() {
        dialerTurnedOff()
        listOf(false, true).forEach { night ->
            frame(night) { ReadableScroll { SettingsScreen(onBack = {}) } }
            compose.onRoot().captureRoboImage(
                "src/test/screenshots/settings_call_screen_warning_phone_${if (night) "dark" else "light"}.png",
                roborazziOptions = options
            )
        }
    }

    @Test
    fun tabsDialogPictures() {
        dialerTurnedOff()
        settings.update { it.copy(welcomeSeen = true, dialpadHintSeen = true, lastTab = TopDestination.FAVORITES.ordinal) }
        listOf(false, true).forEach { night ->
            frame(night) {
                MainTabs(onOpenSettings = {}, onOpenNumber = {}, onShowNumber = { _, _ -> }, shownCalls = emptyList(), contacts = emptyList())
            }
            compose.onNodeWithText(askTitle).assertIsDisplayed()
            captureScreenRoboImage(
                "src/test/screenshots/tabs_call_screen_ask_phone_${if (night) "dark" else "light"}.png",
                roborazziOptions = options
            )
        }
    }
}
