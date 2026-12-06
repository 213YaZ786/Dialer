package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.os.PersistableBundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.CarrierConfigManager
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.network.CellWatch
import com.yaz.dialer.core.network.Protocol
import com.yaz.dialer.feature.dialpad.CallSubjectDialog
import com.yaz.dialer.feature.dialpad.DialpadScreen
import com.yaz.dialer.feature.dialpad.getDefaultSharedPreferences
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSubscriptionManager

/**
 * The dialpad, drawn by the app's own DialpadScreen over Calls' fixed people and calls (its `entries` and `calls`):
 * empty as it opens, then with digits typed that match a saved name and a recent number. Written as Frontr's
 * SettingsScreenshotTest draws the real screen
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class DialpadScreenshotTest : ScreenshotBase() {

    @Before
    fun allow() {
        shadowOf(compose.activity.application).grantPermissions(
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE
        )
    }

    private fun pad(
        name: String,
        typed: String,
        plain: Boolean = false,
        edge: Boolean = false,
        window: Boolean = false,
        held: Boolean = false,
        interact: () -> Unit = {}
    ) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            DialpadScreen(initial = typed, onClose = {}, entries = Calls.people, calls = log)
        }
        if (edge) {
            captureEdge(name, interact = interact, window = window, held = held, body = body)
        } else {
            capture(name, interact = interact, window = window, plain = plain, held = held, body = body)
        }
    }

    @Test
    fun empty() = pad("dialpad", "")

    @Test
    fun emptyPlain() = pad("dialpad", "", plain = true)

    // "56" spells "Jo" (J on 5, o on 6): Joëlle Martin by her name, and the numbers holding 56.
    @Test
    fun typed() = pad("dialpad_typed", "56")

    @Test
    fun typedEdge() = pad("dialpad_typed", "56", edge = true)

    // A code longer than the width holds at 24 sp: the digits shrink to LineageOS's minimum, then their start is cut
    // and their end stays in view, as ResizingTextEditText
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-22.2/java/com/android/dialer/widget/ResizingTextEditText.java#onTextChanged
    @Test
    fun long() = pad("dialpad_long", "*#*#4636#*#*0612345678901")

    @Test
    fun longEdge() = pad("dialpad_long", "*#*#4636#*#*0612345678901", edge = true)

    // An emergency number: "Emergency call" in red in the line the place holds otherwise, the number where it was.
    @Test
    fun emergency() = pad("dialpad_emergency", "112")

    // Text on the clipboard: Paste between Voicemail and SOS, in their row under the digits (the pill reads the clip's
    // MIME type as TextView's canPasteAsPlainText does, no classifier).
    // https://raw.githubusercontent.com/LineageOS/android_frameworks_base/lineage-23.0/core/java/android/widget/TextView.java#canPasteAsPlainText
    private fun phoneClip() {
        val clip = ClipData.newPlainText("", "+33 6 12 34 56 78")
        compose.activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    @Test
    fun paste() {
        phoneClip()
        pad("dialpad_paste", "")
    }

    @Test
    fun pasteEdge() {
        phoneClip()
        pad("dialpad_paste", "", edge = true)
    }

    // Out of service on a carrier that asks for the warning (requests.md point 28): the empty dialpad's hint reads
    // "Emergency calling not available", whole at 200 % and on a 360 dp phone (its autoSize). The carrier config and the
    // service state are Robolectric's ShadowTelephonyManager's; the hint is asked off the main thread, so the picture
    // waits for it.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#updateDialpadHint
    private fun outOfService() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val telephony = shadowOf(compose.activity.getSystemService(TelephonyManager::class.java))
        telephony.setCarrierConfig(PersistableBundle().apply { putInt(CarrierConfigManager.KEY_EMERGENCY_NOTIFICATION_DELAY_INT, 0) })
        telephony.setServiceState(ServiceState().apply { setState(ServiceState.STATE_OUT_OF_SERVICE) })
    }

    private val warningShown: () -> Unit = {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(NO_EMERGENCY).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun noEmergency() {
        outOfService()
        pad("dialpad_no_emergency", "", interact = warningShown)
    }

    @Test
    fun noEmergencyEdge() {
        outOfService()
        pad("dialpad_no_emergency", "", edge = true, interact = warningShown)
    }

    // The network a call would go over, under the digits as the call screen's line (requests.md point 33): its words
    // alone, in red on 2G, the Wi-Fi icon before "Wi-Fi calling". One SIM (Robolectric's ShadowSubscriptionManager), put
    // on the network as the debug build's DebugNetworkReceiver does (CellWatch.forced), let go after, as
    // CallScreenshotTest#twoG.
    // https://github.com/robolectric/robolectric/blob/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowSubscriptionManager.java#setActiveSubscriptionInfos
    private fun onNetwork(protocol: Protocol, draw: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val subscriptions = compose.activity.getSystemService(SubscriptionManager::class.java)
        shadowOf(subscriptions).setActiveSubscriptionInfos(
            ShadowSubscriptionManager.SubscriptionInfoBuilder.newBuilder().setId(1).setDisplayName("SIM").buildSubscriptionInfo()
        )
        CellWatch.forced.value = protocol
        try {
            draw()
        } finally {
            CellWatch.forced.value = null
        }
    }

    @Test
    fun twoG() = onNetwork(Protocol.G2) { pad("dialpad_2g", "") }

    @Test
    fun twoGEdge() = onNetwork(Protocol.G2) { pad("dialpad_2g", "", edge = true) }

    @Test
    fun wifiTyped() = onNetwork(Protocol.WIFI) { pad("dialpad_wifi_typed", "56") }

    // Requests.md point 18: the overflow's menu and the note's dialog, with two SIMs that send a subject (Robolectric's
    // ShadowTelecomManager, each enabled as the hidden PhoneAccount.Builder.setIsEnabled marks a SIM's account), the
    // second Telecom's default; let go after. The menu opens above the keys (Call via with its SIM, Add 2-sec pause, Add
    // wait, Call with a note); Call with a note opens the dialog with the number, two notes in its history.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#buildOptionsMenu
    private fun twoSims(draw: () -> Unit) {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        val telecom = compose.activity.getSystemService(TelecomManager::class.java)
        val handles = listOf("1" to "Orange", "2" to "Free").map { (id, label) ->
            val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
            val builder = PhoneAccount.builder(handle, label)
                .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
                .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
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

    private fun openMenu() {
        compose.onNodeWithContentDescription("More options").performClick()
        compose.waitForIdle()
    }

    @Test
    fun menu() = twoSims { pad("dialpad_menu", "0612345678", window = true, interact = ::openMenu) }

    @Test
    fun menuEdge() = twoSims { pad("dialpad_menu", "0612345678", edge = true, window = true, interact = ::openMenu) }

    // The note's dialog never rests (waitForIdle stays busy while it is open), so it is drawn on a held clock: the
    // menu's window given frames to lay out, as CallScreenshotTest's frames, then the dialog's frames on the clock
    // alone, never waiting for idle.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/FoldersScreenshotTest.kt#menuTravel
    private fun frames(count: Int = 30) = repeat(count) {
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
    }

    private fun openNote() {
        compose.onNodeWithContentDescription("More options").performClick()
        frames()
        compose.onNodeWithText("Call with a note").performClick()
        repeat(30) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun withHistory(draw: () -> Unit) {
        val prefs = getDefaultSharedPreferences(compose.activity)
        CallSubjectDialog.saveSubjectHistory(prefs, mutableListOf("On my way", "Running late"))
        try {
            draw()
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun note() = twoSims { withHistory { pad("dialpad_note", "0612345678", window = true, held = true, interact = ::openNote) } }

    @Test
    fun noteEdge() = twoSims {
        withHistory { pad("dialpad_note", "0612345678", edge = true, window = true, held = true, interact = ::openNote) }
    }

    private companion object {
        const val NO_EMERGENCY = "Emergency calling not available"
    }
}
