package com.yaz.dialer.feature.settings

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 22: Settings' "Quick responses" tile opens Telecom's own page, as the model's
 * DialerSettingsActivity#onCreatePreferences builds its quick responses entry, and is hidden on a phone where nothing
 * answers that intent.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/settings/DialerSettingsActivity.java#onCreatePreferences
 * Telecom's page registered as Robolectric's ShadowPackageManagerTest registers an activity and its filter:
 * https://github.com/robolectric/robolectric/blob/master/robolectric/src/test/java/org/robolectric/shadows/ShadowPackageManagerTest.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class QuickResponsesTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // Telecom's RespondViaSmsSettings, as packages/services/Telecomm's manifest declares it.
    // https://android.googlesource.com/platform/packages/services/Telecomm/+/refs/heads/main/AndroidManifest.xml
    private fun installTelecomPage() {
        val telecom = ComponentName("com.android.server.telecom", "com.android.server.telecom.RespondViaSmsSettings")
        val packages = shadowOf(context.packageManager)
        packages.addActivityIfNotPresent(telecom)
        packages.addIntentFilterForActivity(
            telecom,
            IntentFilter(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        )
    }

    @Test
    fun `the tile opens Telecom's quick responses page`() {
        assertEquals(TelecomManager.ACTION_SHOW_RESPOND_VIA_SMS_SETTINGS, quickResponseSettingsIntent().action)
    }

    @Test
    fun `the tile is hidden when nothing answers and shown when Telecom does`() {
        assertFalse(canShowQuickResponseSettings(context))
        installTelecomPage()
        assertTrue(canShowQuickResponseSettings(context))
        assertEquals(
            "com.android.server.telecom",
            quickResponseSettingsIntent().resolveActivity(context.packageManager)?.packageName
        )
    }
}
