package com.yaz.dialer.data.calllog

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.graphics.Color
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 30: a call's account under its row, as LineageOS Dialer's PhoneAccountUtils and CallLogCache
 * (Apache-2.0) give it: the label and highlight colour only when the phone has more than one call capable account,
 * read with READ_PHONE_STATE, the handle composed back from the call log's component name and id; over Robolectric's
 * ShadowTelecomManager as DialpadMenuTest registers its SIMs.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneAccountUtils.java
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CallLogCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val telecom = context.getSystemService(TelecomManager::class.java)
    private val registered = mutableListOf<PhoneAccountHandle>()
    private val component = "com.android.phone/com.android.services.telephony.TelephonyConnectionService"

    @After
    fun unregister() {
        registered.forEach { telecom.unregisterPhoneAccount(it) }
    }

    private fun account(id: String, label: String, color: Int): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName.unflattenFromString(component)!!, id)
        val builder = PhoneAccount.builder(handle, label)
            .setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
            .setHighlightColor(color)
        // PhoneAccount.Builder.setIsEnabled marks the SIMs' own (getCallCapablePhoneAccounts lists only enabled ones).
        PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
        telecom.registerPhoneAccount(builder.build())
        registered += handle
        return handle
    }

    private fun allowPhoneState() = shadowOf(context).grantPermissions(Manifest.permission.READ_PHONE_STATE)

    @Test
    fun twoSimsGiveTheLabelAndColour() {
        allowPhoneState()
        account("1", "Orange", Color.rgb(255, 121, 0))
        account("2", "Free", Color.rgb(205, 30, 37))
        val cache = CallLogCache(context)
        val handle = TelecomUtil.composePhoneAccountHandle(component, "2")
        assertEquals("Free", cache.getAccountLabel(handle))
        assertEquals(Color.rgb(205, 30, 37), cache.getAccountColor(handle))
    }

    @Test
    fun oneSimSaysNothing() {
        allowPhoneState()
        account("1", "Orange", Color.rgb(255, 121, 0))
        val cache = CallLogCache(context)
        val handle = TelecomUtil.composePhoneAccountHandle(component, "1")
        assertNull(cache.getAccountLabel(handle))
    }

    @Test
    fun withoutPhoneStateNothingIsRead() {
        account("1", "Orange", Color.rgb(255, 121, 0))
        account("2", "Free", Color.rgb(205, 30, 37))
        val handle = TelecomUtil.composePhoneAccountHandle(component, "1")
        assertNull(CallLogCache(context).getAccountLabel(handle))
    }

    @Test
    fun noAccountInTheLogNoLabel() {
        allowPhoneState()
        account("1", "Orange", Color.rgb(255, 121, 0))
        account("2", "Free", Color.rgb(205, 30, 37))
        assertNull(TelecomUtil.composePhoneAccountHandle(null, null))
        assertNull(TelecomUtil.composePhoneAccountHandle("", "1"))
        assertNull(CallLogCache(context).getAccountLabel(null))
    }

    @Test
    fun theCacheKeepsALabelUntilReset() {
        allowPhoneState()
        val first = account("1", "Orange", Color.rgb(255, 121, 0))
        account("2", "Free", Color.rgb(205, 30, 37))
        val cache = CallLogCache(context)
        assertEquals("Orange", cache.getAccountLabel(first))
        telecom.unregisterPhoneAccount(first)
        registered -= first
        account("1", "Orange Pro", Color.rgb(255, 121, 0))
        assertEquals("Orange", cache.getAccountLabel(first))
        cache.reset()
        assertEquals("Orange Pro", cache.getAccountLabel(first))
    }
}
