package com.yaz.dialer.screenshot

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.telecom.TelecomManager
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.feature.settings.SettingsScreen
import com.yaz.dialer.navigation.ReadableScroll
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings as drawn on a phone and a tablet, by day and by night, with the settings a first run has (the store reads
 * an empty files folder). Ported from Frontr's SettingsScreenshotTest
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
 * as it opens (the sections folded on a phone, the first one's page beside the list on a tablet), then each section
 * opened by a tap on its row, as Compose's testing guide taps a node found by its text. Drawn inside ReadableScroll,
 * as DialerApp's Settings route draws it. Koin is started by ScreenshotBase.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36])
class SettingsScreenshotTest : ScreenshotBase() {

    // Telecom's quick responses page, which every phone has (its RespondViaSmsSettings activity behind
    // ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS), so the Calls section shows its tile as on a phone (requests.md point 22).
    // https://android.googlesource.com/platform/packages/services/Telecomm/+/refs/heads/main/AndroidManifest.xml
    // Registered as Robolectric's ShadowPackageManagerTest registers an activity and its filter
    // (addActivityIfNotPresent, addIntentFilterForActivity):
    // https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowPackageManagerTest.java
    @Before
    fun telecomQuickResponses() {
        val telecom = ComponentName("com.android.server.telecom", "com.android.server.telecom.RespondViaSmsSettings")
        val packages = shadowOf(compose.activity.packageManager)
        packages.addActivityIfNotPresent(telecom)
        packages.addIntentFilterForActivity(
            telecom,
            IntentFilter(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        )
    }

    // A row is found by its text: on a tablet the open section's name is on its row and on its page, so the first.
    private fun tap(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
    }

    private fun screen(name: String, open: String? = null, plain: Boolean = false) =
        capture(name, interact = { if (open != null) tap(open) }, plain = plain) {
            ReadableScroll { SettingsScreen(onBack = {}) }
        }

    @Test
    fun folded() = screen("settings")

    @Test
    fun foldedPlain() = screen("settings", plain = true)

    @Test
    fun calls() = screen("settings_calls", open = "Calls")

    @Test
    fun network() = screen("settings_network", open = "Network security")

    @Test
    fun phone() = screen("settings_phone", open = "Phone")

    @Test
    fun appearance() = screen("settings_appearance", open = "Appearance")

    @Test
    fun appearancePlain() = screen("settings_appearance", open = "Appearance", plain = true)

    @Test
    fun about() = screen("settings_about", open = "About")

    // The first section at 200 % and on a 360 dp phone.
    @Test
    fun callsEdge() = captureEdge("settings_calls", interact = { tap("Calls") }) {
        ReadableScroll { SettingsScreen(onBack = {}) }
    }

    // About, whose version and Thanks are the page's text, at 200 % and on a 360 dp phone, as Frontr's captureEdge.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/ScreenshotBase.kt#captureEdge
    @Test
    fun aboutEdge() = captureEdge("settings_about", interact = { tap("About") }) {
        ReadableScroll { SettingsScreen(onBack = {}) }
    }

    // About with Store installed (ours, holding its door), as SettingsBothWaysTest.updateByItself sets it up: "Update by
    // itself" off, Store updating the app, so no Updates choice. Opened as Frontr's about() opens its section:
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
    @Test
    @Config(shadows = [SettingsBothWaysTest.SignedStore::class])
    fun aboutWithStore() {
        org.robolectric.Shadows.shadowOf(compose.activity.packageManager)
            .installPackage(android.content.pm.PackageInfo().apply { packageName = "com.yaz.store" })
        org.robolectric.Shadows.shadowOf(compose.activity.application).grantPermissions("com.yaz.store.permission.DOOR")
        screen("settings_about_store", open = "About")
    }

    // Pure black is hidden under a light theme (Frontr's dependent setting); the default theme follows the system.
    // https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/screenshot/SettingsScreenshotTest.kt#SettingsScreenshotTest
    @Test
    fun appearanceLight() {
        settings.update { it.copy(themeMode = com.yaz.dialer.data.settings.ThemeMode.LIGHT) }
        capture("settings_appearance_light_theme", interact = { tap("Appearance") }, plain = true) {
            ReadableScroll { SettingsScreen(onBack = {}) }
        }
    }
}
