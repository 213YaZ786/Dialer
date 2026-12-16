package com.yaz.dialer.core.call

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 64: *#07# opens the regulatory information, as LineageOS's SpecialCharSequenceMgr.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/SpecialCharSequenceMgr.java#handleRegulatoryInfoDisplay
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class RegulatoryInfoTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun theCodeOpensTheRegulatoryInformation() {
        assertTrue(Dialing.special(app, "*#07#"))
        assertEquals(Settings.ACTION_SHOW_REGULATORY_INFO, shadowOf(app).nextStartedActivity?.action)
    }

    @Test
    fun anotherStringDoesNotOpenIt() {
        assertFalse(Dialing.special(app, "*#07"))
        assertFalse(Dialing.special(app, "*#070#"))
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
