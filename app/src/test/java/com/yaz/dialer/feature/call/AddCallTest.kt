package com.yaz.dialer.feature.call

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.MainActivity
import com.yaz.dialer.feature.dialpad.isAddCallMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 89. MainActivity's window keeps the keyboard hidden as LineageOS Dialer's MainActivity
 * (stateAlwaysHidden), read from the package manager; the call screen's Add call starts the dialer as LineageOS
 * InCallUI's TelecomAdapter#addCall: ACTION_DIAL, FLAG_ACTIVITY_NEW_TASK and the add_call_mode extra the dialpad reads.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/AndroidManifest.xml#MainActivity
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/TelecomAdapter.java#addCall
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class AddCallTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    // SOFT_INPUT_ADJUST_RESIZE is deprecated for edge to edge windows, still the manifest's value read here.
    @Suppress("DEPRECATION")
    @Test
    fun mainActivityKeepsTheKeyboardHidden() {
        val info: ActivityInfo = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
        )
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            info.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        )
    }

    @Test
    fun addCallStartsTheDialerInAddCallMode() {
        addCall(app)
        val started: Intent? = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        started!!
        assertEquals(Intent.ACTION_DIAL, started.action)
        assertEquals(ComponentName(app, MainActivity::class.java), started.component)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertTrue(started.getBooleanExtra("add_call_mode", false))
        assertTrue(isAddCallMode(started))
    }
}
