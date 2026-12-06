package com.yaz.dialer.feature.dialpad

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.PersistableBundle
import android.telephony.CarrierConfigManager
import android.telephony.ServiceState
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The dialpad's "Emergency calling not available" (requests.md point 28), decided as LineageOS Dialer's
 * DialpadFragment#shouldShowEmergencyCallWarning decides it, one case per branch: no READ_PHONE_STATE, no warning; the carrier's
 * KEY_EMERGENCY_NOTIFICATION_DELAY_INT at -1 or not given, none; otherwise out of service or radio off, the warning;
 * emergency only or in service, none; an unknown state (the model's AssertionError), none.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/DialpadFragment.java#shouldShowEmergencyCallWarning
 * The carrier config and the service state are Robolectric's ShadowTelephonyManager's (setCarrierConfig,
 * setServiceState), the permission its ShadowApplication's.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class EmergencyCallWarningTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun phone(permission: Boolean = true, delay: Int? = 0, state: Int = ServiceState.STATE_OUT_OF_SERVICE) {
        if (permission) shadowOf(context as Application).grantPermissions(Manifest.permission.READ_PHONE_STATE)
        else shadowOf(context as Application).denyPermissions(Manifest.permission.READ_PHONE_STATE)
        val telephony = shadowOf(context.getSystemService(TelephonyManager::class.java))
        telephony.setCarrierConfig(PersistableBundle().apply {
            if (delay != null) putInt(CarrierConfigManager.KEY_EMERGENCY_NOTIFICATION_DELAY_INT, delay)
        })
        telephony.setServiceState(ServiceState().apply { setState(state) })
    }

    private fun warned() = shouldShowEmergencyCallWarning(context)

    @Test
    fun noPermissionNoWarning() {
        phone(permission = false)
        assertEquals(false, warned())
    }

    @Test
    fun delayMinusOneNoWarning() {
        phone(delay = -1)
        assertEquals(false, warned())
    }

    @Test
    fun delayNotGivenNoWarning() {
        phone(delay = null)
        assertEquals(false, warned())
    }

    @Test
    fun outOfServiceWarns() {
        phone(state = ServiceState.STATE_OUT_OF_SERVICE)
        assertEquals(true, warned())
    }

    @Test
    fun powerOffWarns() {
        phone(state = ServiceState.STATE_POWER_OFF)
        assertEquals(true, warned())
    }

    @Test
    fun emergencyOnlyNoWarning() {
        phone(state = ServiceState.STATE_EMERGENCY_ONLY)
        assertEquals(false, warned())
    }

    @Test
    fun inServiceNoWarning() {
        phone(state = ServiceState.STATE_IN_SERVICE)
        assertEquals(false, warned())
    }

    // The model throws an AssertionError here; the dialpad keeps its own hint.
    @Test
    fun unknownStateNoWarning() {
        phone(state = 42)
        assertEquals(false, warned())
    }

    // Any delay the carrier gives, not only 0, asks for the warning.
    @Test
    fun anyDelayWarns() {
        phone(delay = 5_000)
        assertEquals(true, warned())
    }
}
