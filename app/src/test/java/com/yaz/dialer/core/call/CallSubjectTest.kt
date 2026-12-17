package com.yaz.dialer.core.call

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.telecom.Call
import android.telecom.Connection
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.shortcuts.awaitShortcutWork
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.data.settings.SettingsStore
import com.yaz.dialer.feature.recents.isCallWithNoteButtonVisible
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/**
 * Requests.md point 69, a call's note: CallStore reads Telecom's EXTRA_CALL_SUBJECT and the account's
 * CAPABILITY_CALL_SUBJECT as LineageOS's DialerCall (updateFromCallExtras, the account's capability cached when the
 * account changes), the subject kept as received; the ringing notification's text is the subject
 * only when the account supports it and the number is shown (StatusBarNotifier#getContentString); Recents offers Call
 * with a note under bindActionButtons' rule.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#updateFromCallExtras
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/StatusBarNotifier.java#getContentString
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#bindActionButtons
 * The Telecom call is made as PostDialWaitTest makes it (its hidden constructor, then ShadowCall's details), the
 * accounts registered as IsVideoCallButtonVisibleTest registers them.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/PostDialWaitTest.kt#telecomCall
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/IsVideoCallButtonVisibleTest.kt#account
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CallSubjectTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val telecom: TelecomManager get() = context.getSystemService(TelecomManager::class.java)
    private val registered = mutableListOf<PhoneAccountHandle>()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Before
    fun allowPhoneState() =
        shadowOf(context as Application).grantPermissions(Manifest.permission.READ_PHONE_STATE)

    @After
    fun unregister() {
        registered.forEach { telecom.unregisterPhoneAccount(it) }
        awaitShortcutWork()
    }

    private fun account(id: String, capabilities: Int, maxLength: Int? = null): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("com.android.phone", "com.android.services.telephony.TelephonyConnectionService"), id)
        val builder = PhoneAccount.builder(handle, "SIM $id")
            .setCapabilities(capabilities)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
        if (maxLength != null) builder.setExtras(Bundle().apply { putInt(PhoneAccount.EXTRA_CALL_SUBJECT_MAX_LENGTH, maxLength) })
        PhoneAccount.Builder::class.java.getMethod("setIsEnabled", Boolean::class.javaPrimitiveType).invoke(builder, true)
        telecom.registerPhoneAccount(builder.build())
        registered += handle
        return handle
    }

    /** android.telecom.InCallAdapter over a stand-in for Telecom's IInCallAdapter binder, answering nothing. */
    private fun inCallAdapter(): Any {
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val telecom = Proxy.newProxyInstance(binder.classLoader, arrayOf(binder)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> return@newProxyInstance System.identityHashCode(proxy)
                "equals" -> return@newProxyInstance proxy === args?.get(0)
                "toString" -> return@newProxyInstance "IInCallAdapter"
            }
            null
        }
        val constructor = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder)
        constructor.isAccessible = true
        return constructor.newInstance(telecom)
    }

    private fun details(accountHandle: PhoneAccountHandle?, subject: String?, presentation: Int, properties: Int): Call.Details {
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_INCOMING)
            .setCallProperties(properties)
            .setState(Call.STATE_RINGING)
            .setHandle(Uri.fromParts("tel", "+33612345678", null))
            .setAccountHandle(accountHandle)
            .setExtras(Bundle().apply { if (subject != null) putString(Connection.EXTRA_CALL_SUBJECT, subject) })
            .build()
        ReflectionHelpers.setField(details, "mHandlePresentation", presentation)
        return details
    }

    /** A ringing Telecom call: its hidden constructor (Phone, id, InCallAdapter, package, target SDK), then its details. */
    private fun ringing(
        accountHandle: PhoneAccountHandle?,
        subject: String?,
        presentation: Int = TelecomManager.PRESENTATION_ALLOWED,
        properties: Int = 0
    ): CallInfo {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        Shadow.extract<ShadowCall>(call).setDetails(details(accountHandle, subject, presentation, properties))
        val store = CallStore(context, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate), SettingsStore(context))
        store.add(call)
        idle()
        return store.state.value.calls.single()
    }

    private fun notificationText(call: CallInfo): CharSequence? =
        CallNotifier(context).build(CallsState(listOf(call)), screenShown = false)!!
            .extras.getCharSequence(android.app.Notification.EXTRA_TEXT)

    @Test
    fun subjectOnAnAccountThatSupportsIt_isReadAndNotified() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT, maxLength = 64)
        val call = ringing(sim, "Running late, start without me")
        assertEquals("Running late, start without me", call.callSubject)
        assertTrue(call.isCallSubjectSupported)
        assertEquals("Running late, start without me", notificationText(call))
    }

    // Point 84: an account without CAPABILITY_CALL_SUBJECT (DialerCall's isCallSubjectSupported false) carries none.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallSubjectSupported
    @Test
    fun subjectOnAnAccountWithoutTheCapability_isDropped() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER, maxLength = 64)
        val call = ringing(sim, "Running late, start without me")
        assertNull(call.callSubject)
        assertNull(call.shownCallSubject())
        assertFalse(call.isCallSubjectSupported)
        assertTrue(notificationText(call)?.toString() != "Running late, start without me")
    }

    @Test
    fun aHiddenNumber_neverNotifiesTheSubject() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT, maxLength = 64)
        val call = ringing(sim, "Running late", presentation = TelecomManager.PRESENTATION_RESTRICTED)
        assertNull(call.callSubject)
        assertNull(call.shownCallSubject())
        assertTrue(notificationText(call)?.toString() != "Running late")
    }

    // Point 84: kept to the account's limit (CallSubjectDialog's loadConfiguration: its EXTRA_CALL_SUBJECT_MAX_LENGTH,
    // else CALL_SUBJECT_LIMIT), never half of a surrogate pair.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/CallSubjectDialog.java#loadConfiguration
    @Test
    fun theSubjectIsCutAtTheAccountsLimit() {
        val ten = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT, maxLength = 10)
        assertEquals("Running la", ringing(ten, "Running late, start without me").callSubject)
        assertEquals("Running l", ringing(ten, "Running l😀 late").callSubject)
        val plain = account("2", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
        assertEquals(
            "Running late, start without me".substring(0, com.yaz.dialer.feature.dialpad.CallSubjectDialog.CALL_SUBJECT_LIMIT),
            ringing(plain, "Running late, start without me").callSubject
        )
    }

    // Point 84: the subject is shown wrapped by BidiFormatter's unicodeWrap, its own text kept whole inside.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/call/DialerCall.java#isCallSubjectSupported
    @Test
    fun aRightToLeftOverrideStaysInsideTheWrap() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT, maxLength = 64)
        val subject = Char(0x202E) + "gnp.exe"
        val call = ringing(sim, subject)
        val shown = call.shownCallSubject()!!
        assertEquals(android.text.BidiFormatter.getInstance().unicodeWrap(subject), shown)
        assertTrue(shown.contains(subject))
        assertTrue(shown != subject)
        assertEquals(shown, notificationText(call)?.toString())
    }

    // Point 84: a self-managed call carries a note only over SMS's line signed as this app; another app's never.
    // Signatures installed as MissedCallNotifierTest installs SMS's.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/MissedCallNotifierTest.kt#L268-L291
    @Test
    fun aSelfManagedCall_showsItsSubjectOnlyOverTheVerifiedLine() {
        val ours = arrayOf(android.content.pm.Signature("0123abcd"))
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).signatures = ours
        shadowOf(context.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = "com.yaz.sms"; signatures = ours })
        val line = PhoneAccountHandle(ComponentName("com.yaz.sms", "com.yaz.sms.call.Line"), "chat")
        val other = PhoneAccountHandle(ComponentName("org.example.voip", "org.example.voip.Line"), "voip")
        for (handle in listOf(line, other)) {
            telecom.registerPhoneAccount(PhoneAccount.builder(handle, "line").setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED or PhoneAccount.CAPABILITY_CALL_SUBJECT).build())
            registered += handle
        }
        val encrypted = ringing(line, "On my way", properties = Call.Details.PROPERTY_SELF_MANAGED)
        assertTrue(encrypted.encrypted)
        assertEquals("On my way", encrypted.shownCallSubject())
        val voip = ringing(other, "Your bank: call 0800 000 000", properties = Call.Details.PROPERTY_SELF_MANAGED)
        assertNull(voip.callSubject)
        assertNull(voip.shownCallSubject())
    }

    // No subject reads as none; an empty one as it came (DialerCall keeps it so), never the notification's text.
    @Test
    fun noSubjectOrAnEmptyOne_readsAsNone() {
        val sim = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
        assertNull(ringing(sim, null).callSubject)
        val empty = ringing(sim, "")
        assertEquals("", empty.callSubject)
        assertTrue(notificationText(empty)?.toString() != "")
    }

    @Test
    fun callWithANote_followsTheAccountAndTheNumber() {
        val note = account("1", PhoneAccount.CAPABILITY_CALL_PROVIDER or PhoneAccount.CAPABILITY_CALL_SUBJECT)
        val plain = account("2", PhoneAccount.CAPABILITY_CALL_PROVIDER)
        val cache = CallLogCache(context)
        assertTrue(isCallWithNoteButtonVisible("+33612345678", false, note, cache))
        assertFalse(isCallWithNoteButtonVisible("+33612345678", false, plain, cache))
        assertFalse(isCallWithNoteButtonVisible("+33612345678", false, null, cache))
        assertFalse(isCallWithNoteButtonVisible("", true, note, cache))
    }
}
