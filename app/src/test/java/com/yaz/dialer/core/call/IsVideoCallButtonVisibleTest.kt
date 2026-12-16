package com.yaz.dialer.core.call

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.data.calllog.CallLogCache
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Requests.md point 68: the video call entry's rule, LineageOS Dialer's CallLogListItemViewHolder bindActionButtons
 * (CallUtil.isVideoEnabled and hasPlacedCarrierVideoCall or canSupportCarrierVideoCall), over Robolectric's
 * ShadowTelecomManager's accounts as DialpadMenuTest registers them.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#bindActionButtons
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class IsVideoCallButtonVisibleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val telecom: TelecomManager get() = context.getSystemService(TelecomManager::class.java)
    private val registered = mutableListOf<PhoneAccountHandle>()

    @Before
    fun allowPhoneState() =
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_PHONE_STATE)

    @After
    fun unregister() {
        registered.forEach { telecom.unregisterPhoneAccount(it) }
        shadowOf(telecom).removeDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL)
    }

    // A SIM's account as Telecom lists it, as DialpadMenuTest's account.
    private fun account(id: String, capabilities: Int): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
        val builder = PhoneAccount.builder(handle, "SIM $id")
            .setCapabilities(capabilities)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
        PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
        telecom.registerPhoneAccount(builder.build())
        registered += handle
        return handle
    }

    private fun visible(number: String = NUMBER, hidden: Boolean = false, isVideoShown: Boolean, accountHandle: PhoneAccountHandle?) =
        isVideoCallButtonVisible(context, number, hidden, isVideoShown, accountHandle, CallLogCache(context))

    @Test
    fun videoDisabled_hidesTheButton() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim)
        assertFalse(visible(isVideoShown = true, accountHandle = sim))
    }

    @Test
    fun videoEnabledAndVideoCallPlacedOverTheDefaultService_showsTheButton() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING)
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim)
        assertTrue(visible(isVideoShown = true, accountHandle = sim))
    }

    @Test
    fun videoEnabledNoVideoCallPresenceNotReliable_hidesTheButton() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING)
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim)
        assertFalse(visible(isVideoShown = false, accountHandle = sim))
        assertFalse(visible(isVideoShown = false, accountHandle = null))
    }

    @Test
    fun presenceReliableButNoCarrierPresence_hidesTheButton() {
        val sim = account(
            "1",
            PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING or
                PhoneAccount.CAPABILITY_VIDEO_CALLING_RELIES_ON_PRESENCE
        )
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim)
        assertTrue(CallLogCache(context).canRelyOnVideoPresence())
        assertFalse(visible(isVideoShown = false, accountHandle = null))
    }

    @Test
    fun hiddenOrEmptyNumber_hidesTheButton() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING)
        shadowOf(telecom).setDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL, sim)
        assertFalse(visible(hidden = true, isVideoShown = true, accountHandle = sim))
        assertFalse(visible(number = "", isVideoShown = true, accountHandle = sim))
    }

    @Test
    fun hasPlacedCarrierVideoCall_needsTheDefaultAccountsService() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_VIDEO_CALLING)
        val other = PhoneAccountHandle(ComponentName("com.example.voip", "com.example.voip.Service"), "x")
        assertTrue(hasPlacedCarrierVideoCall(true, sim, sim))
        assertFalse(hasPlacedCarrierVideoCall(true, other, sim))
        assertFalse(hasPlacedCarrierVideoCall(true, sim, null))
        assertFalse(hasPlacedCarrierVideoCall(false, sim, sim))
    }

    private companion object {
        const val NUMBER = "+33698765432"
    }
}
