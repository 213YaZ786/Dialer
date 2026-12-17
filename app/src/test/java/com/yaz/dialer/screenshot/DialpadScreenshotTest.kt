package com.yaz.dialer.screenshot

import android.Manifest
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.PersistableBundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.CarrierConfigManager
import android.telephony.ServiceState
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.yaz.dialer.ui.glass.glassGround
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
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
        entries: List<PhoneEntry> = Calls.people,
        interact: () -> Unit = {}
    ) {
        val log = Calls.log(compose.activity.packageName)
        val body: @androidx.compose.runtime.Composable () -> Unit = {
            DialpadScreen(initial = typed, onClose = {}, entries = entries, calls = log)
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

    // The 5 held down, on the phone by day: its press (Clickable's press interaction, emitted on the down) morphs the
    // key to the large icon button's pressed shape. DialpadBehaviourTest's firstFrame around the dialpad, the picture
    // taken as ScreenshotBase's capture takes it, pixel for pixel at half scale.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/DialpadBehaviourTest.kt#heldKeyHoldsAPress
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#capture
    // not ported: capture's tablet and night pictures (point 111's brief: the phone by day alone)
    @Test
    fun heldKey() {
        val log = Calls.log(compose.activity.packageName)
        org.robolectric.RuntimeEnvironment.setQualifiers("w411dp-h914dp-420dpi")
        compose.activity.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
                com.yaz.dialer.ui.theme.DialerTheme(darkTheme = false, dynamicColor = false) {
                    val look = com.yaz.dialer.ui.glass.rememberGlassLook(
                        androidx.compose.material3.MaterialTheme.colorScheme, true, quiet = true, liquidZones = true
                    )
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.yaz.dialer.ui.glass.LocalGlass provides look,
                        androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                        com.yaz.dialer.ui.component.LocalLeftHanded provides false
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.fillMaxSize()
                                .glassGround(look, androidx.compose.material3.MaterialTheme.colorScheme.background)
                        ) {
                            DialpadScreen(initial = "", onClose = {}, entries = Calls.people, calls = log)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val five = androidx.compose.ui.test.hasContentDescription("5") and androidx.compose.ui.test.hasClickAction()
        compose.onNode(five).performTouchInput { down(center) }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(
            "src/test/screenshots/dialpad_key_held_phone_light.png",
            roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(
                compareOptions = com.github.takahirom.roborazzi.RoborazziOptions.CompareOptions(changeThreshold = 0f),
                recordOptions = com.github.takahirom.roborazzi.RoborazziOptions.RecordOptions(resizeScale = 0.5)
            )
        )
        compose.onNode(five).performTouchInput { up() }
    }

    // "56" spells "Jo" (J on 5, o on 6): Joëlle Martin by her name, and the numbers holding 56.
    @Test
    fun typed() = pad("dialpad_typed", "56")

    @Test
    fun typedEdge() = pad("dialpad_typed", "56", edge = true)

    // Requests.md point 115: "56" typed on a phone held sideways, 780 by 360 dp, by day and by night: the matches on 4
    // parts, the dialpad on 6 (layout-land/dialpad_fragment.xml), the keys filling the height they are given. The frame
    // and the picture as heldKey's, the window's size its own.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/screenshot/ScreenshotBase.kt#capture
    // not ported: capture's devices (platform: the phone held sideways is a window of its own)
    @Test
    fun typedSideways() {
        val log = Calls.log(compose.activity.packageName)
        listOf(false, true).forEach { night ->
            org.robolectric.RuntimeEnvironment.setQualifiers("w780dp-h360dp-land-xhdpi")
            compose.activity.setContent {
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true) {
                    com.yaz.dialer.ui.theme.DialerTheme(darkTheme = night, dynamicColor = false) {
                        val look = com.yaz.dialer.ui.glass.rememberGlassLook(
                            androidx.compose.material3.MaterialTheme.colorScheme, true, quiet = true, liquidZones = true
                        )
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.yaz.dialer.ui.glass.LocalGlass provides look,
                            androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                            com.yaz.dialer.ui.component.LocalLeftHanded provides false
                        ) {
                            androidx.compose.runtime.key(night) {
                                androidx.compose.foundation.layout.Box(
                                    androidx.compose.ui.Modifier.fillMaxSize()
                                        .glassGround(look, androidx.compose.material3.MaterialTheme.colorScheme.background)
                                ) {
                                    DialpadScreen(initial = "56", onClose = {}, entries = Calls.people, calls = log)
                                }
                            }
                        }
                    }
                }
            }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(
                "src/test/screenshots/dialpad_typed_sideways_phone_${if (night) "dark" else "light"}.png",
                roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(
                    compareOptions = com.github.takahirom.roborazzi.RoborazziOptions.CompareOptions(changeThreshold = 0f),
                    recordOptions = com.github.takahirom.roborazzi.RoborazziOptions.RecordOptions(resizeScale = 0.5)
                )
            )
        }
    }

    // Requests.md point 96: a touch down on the matches slides the dialpad down (MainSearchController's
    // onSearchListTouch, hideDialpad), the list taking the keys' height, the digits at the bottom with Delete and the
    // round dialpad button over them. The down is cancelled, so no row takes a click.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/main/impl/MainSearchController.java#onSearchListTouch
    private fun touchMatches() {
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performTouchInput {
            down(androidx.compose.ui.geometry.Offset(centerX, top + 24.dp.toPx()))
            cancel()
        }
    }

    @Test
    fun keysDown() = pad("dialpad_keys_down", "56", interact = ::touchMatches)

    // Requests.md point 29: the matches as SearchContactViewHolder binds them, with the phone book's rows (the stand-in
    // answering Phone.CONTENT_URI as SearchContactsCursorLoader asks it): a contact with two numbers, her photo (a
    // gradient, no face) beside the first only, the second keeping its room; each number's type before it (Mobile, Work,
    // a custom label); the video camera at the end of the number the carrier says takes video calls.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/searchfragment/cp2/SearchContactViewHolder.java#bind
    private val linaPhoto = "content://com.android.contacts/display_photo/20"

    private val lina = listOf("+33711223344", "+33144556677").map { number ->
        PhoneEntry(contactId = 20, name = "Lina Haddad", number = number, digits = T9.clean(number), photo = linaPhoto, starred = false)
    }

    private val book = Calls.people + lina

    private fun withPhoneBook(draw: () -> Unit) {
        ContactsStandIn.phones = book.map { entry ->
            when (entry.number) {
                "+33711223344" -> ContactsStandIn.StandInPhone(entry, Phone.TYPE_MOBILE, carrierPresence = Phone.CARRIER_PRESENCE_VT_CAPABLE)
                "+33144556677" -> ContactsStandIn.StandInPhone(entry, Phone.TYPE_WORK)
                "+393331234567" -> ContactsStandIn.StandInPhone(entry, Phone.TYPE_CUSTOM, label = "Barca")
                else -> ContactsStandIn.StandInPhone(entry, Phone.TYPE_MOBILE)
            }
        }
        ContactsStandIn.serve(book)
        shadowOf(compose.activity.contentResolver).registerInputStreamSupplier(Uri.parse(linaPhoto)) {
            ByteArrayInputStream(gradientPhoto())
        }
        try {
            draw()
        } finally {
            ContactsStandIn.phones = emptyList()
            ContactsStandIn.people = emptyList()
        }
    }

    // A face's photo with no face, as the tablet's seeded contacts carry: a diagonal gradient, PNG.
    private fun gradientPhoto(): ByteArray {
        val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 192f, 192f, Color.rgb(0, 150, 136), Color.rgb(255, 193, 7), Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawRect(0f, 0f, 192f, 192f, paint)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    // The rows are read off the main thread (the label shows once they are), the photo decoded off it too: the picture
    // waits for the best match's label (the row by the digits, the one always in view; at 200 % the others may stand
    // out of it), then gives the decoder a few rounds.
    private val rowsRead: () -> Unit = {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Mobile", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        repeat(10) {
            Thread.sleep(30)
            compose.waitForIdle()
        }
    }

    // "546" spells "Lin": Lina Haddad by her name, her two numbers.
    @Test
    fun typedPhoto() = withPhoneBook { pad("dialpad_typed_photo", "546", entries = book, interact = rowsRead) }

    @Test
    fun typedPhotoEdge() = withPhoneBook { pad("dialpad_typed_photo", "546", edge = true, entries = book, interact = rowsRead) }

    // "4567" inside numbers: each number's type before it (a custom one, Barca), the typed digits marked in it.
    @Test
    fun typedNumber() = withPhoneBook { pad("dialpad_typed_number", "4567", entries = book, interact = rowsRead) }

    @Test
    fun typedNumberEdge() = withPhoneBook { pad("dialpad_typed_number", "4567", edge = true, entries = book, interact = rowsRead) }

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

    // On 2G the dialpad's one notice at its top (requests.md point 91: no line of the network under the digits, the
    // Wi-Fi case gone with it). One SIM (Robolectric's ShadowSubscriptionManager), put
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
