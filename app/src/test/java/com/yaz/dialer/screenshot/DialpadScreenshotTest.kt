package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.telephony.CarrierConfigManager
import android.telephony.ServiceState
import android.telephony.TelephonyManager
import android.view.textclassifier.TextClassifier
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.dialpad.DialpadScreen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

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

    private fun pad(name: String, typed: String, plain: Boolean = false, edge: Boolean = false, interact: () -> Unit = {}) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            DialpadScreen(initial = typed, onClose = {}, entries = Calls.people, calls = log)
        }
        if (edge) captureEdge(name, interact = interact, body = body) else capture(name, interact = interact, plain = plain, body = body)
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

    // A phone number on the clipboard: Paste between Voicemail and SOS. The text classifier's verdict is set on the
    // clip's description as ClipboardService's applyClassificationAndSendBroadcastLocked sets it (setConfidenceScores,
    // hidden, called through Robolectric's ReflectionHelpers); Robolectric's clipboard keeps that description.
    // https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/main/services/core/java/com/android/server/clipboard/ClipboardService.java#L1157-L1167
    // not ported: applyClassificationAndSendBroadcastLocked (the system's; its setConfidenceScores call is phoneClip's)
    private fun phoneClip() {
        val clip = ClipData.newPlainText("", "+33 6 12 34 56 78")
        ReflectionHelpers.callInstanceMethod<Any?>(
            clip.description,
            "setConfidenceScores",
            ReflectionHelpers.ClassParameter.from(Map::class.java, mapOf(TextClassifier.TYPE_PHONE to 1f))
        )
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

    private companion object {
        const val NO_EMERGENCY = "Emergency calling not available"
    }
}
