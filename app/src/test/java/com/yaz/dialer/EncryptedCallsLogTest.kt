package com.yaz.dialer

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.call.EncryptedCalls
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.CallDetailsBuilder
import org.robolectric.shadows.ShadowCall
import java.lang.reflect.Proxy

/**
 * Requests.md point 74, an encrypted call written once: when the line's PhoneAccount carries
 * EXTRA_LOG_SELF_MANAGED_CALLS, Telecom logs the call and Dialer inserts nothing, its missed answer following the type
 * Telecom gives the row; without the extra, or with no account, Dialer writes its one row as before.
 * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/Call.java#isLoggedSelfManaged
 * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallLogManager.java#onCallStateChanged
 * The Telecom call is made as CallSubjectTest makes it (its hidden constructor, then ShadowCall's details), the
 * account registered as its account().
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/CallSubjectTest.kt#ringing
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class EncryptedCallsLogTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val telecom: TelecomManager get() = context.getSystemService(TelecomManager::class.java)
    private val registered = mutableListOf<PhoneAccountHandle>()

    @After
    fun unregister() = registered.forEach { telecom.unregisterPhoneAccount(it) }

    private fun account(id: String, logSelfManaged: Boolean?): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("com.yaz.sms", "com.yaz.sms.core.call.ChatConnectionService"), id)
        val builder = PhoneAccount.builder(handle, "Encrypted $id")
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
            .addSupportedUriScheme(PhoneAccount.SCHEME_TEL)
        if (logSelfManaged != null) {
            builder.setExtras(Bundle().apply { putBoolean(PhoneAccount.EXTRA_LOG_SELF_MANAGED_CALLS, logSelfManaged) })
        }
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

    /** An ended incoming self-managed Telecom call: its hidden constructor, then its details. */
    private fun ended(accountHandle: PhoneAccountHandle?, cause: Int): Call {
        val constructor = Call::class.java.declaredConstructors.first {
            it.parameterCount == 5 && it.parameterTypes[0].name == "android.telecom.Phone"
        }
        constructor.isAccessible = true
        val call = constructor.newInstance(null, "call1", inCallAdapter(), context.packageName, 36) as Call
        val details = CallDetailsBuilder.newBuilder()
            .setCallDirection(Call.Details.DIRECTION_INCOMING)
            .setCallProperties(Call.Details.PROPERTY_SELF_MANAGED)
            .setState(Call.STATE_DISCONNECTED)
            .setDisconnectCause(DisconnectCause(cause))
            .setHandle(Uri.fromParts(PhoneAccount.SCHEME_TEL, "+33612345678", null))
            .setAccountHandle(accountHandle)
            .build()
        Shadow.extract<ShadowCall>(call).setDetails(details)
        return call
    }

    private fun callLogInserts() =
        shadowOf(context.contentResolver).insertStatements.filter { it.uri == Calls.CONTENT_URI }

    @Test
    fun accountThatAsksTelecomToLog_insertsNothing_missedStillAnswered() {
        val line = account("1", logSelfManaged = true)
        val missed = ended(line, DisconnectCause.MISSED)
        assertTrue(EncryptedCalls.isLoggedSelfManaged(context, missed))
        assertTrue(EncryptedCalls.log(context, missed))
        assertFalse(EncryptedCalls.log(context, ended(line, DisconnectCause.REMOTE)))
        assertFalse(EncryptedCalls.log(context, ended(line, DisconnectCause.REJECTED)))
        assertEquals(0, callLogInserts().size)
    }

    @Test
    fun accountWithoutTheExtra_writesOneRow() {
        val line = account("2", logSelfManaged = null)
        val call = ended(line, DisconnectCause.REMOTE)
        assertFalse(EncryptedCalls.isLoggedSelfManaged(context, call))
        assertTrue(EncryptedCalls.log(context, call))
        val rows = callLogInserts()
        assertEquals(1, rows.size)
        assertEquals(Calls.MISSED_TYPE, rows.single().contentValues.getAsInteger(Calls.TYPE))
    }

    // Point 84: the history's lock mark follows the package's signature, never its name alone. Signatures installed as
    // MissedCallNotifierTest installs SMS's.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/MissedCallNotifierTest.kt#L268-L291
    @Test
    fun oldPackageName_countsOnlySignedAsThisApp() {
        val ours = arrayOf(android.content.pm.Signature("0123abcd"))
        val pm = shadowOf(context.packageManager)
        pm.getInternalMutablePackageInfo(context.packageName).signatures = ours
        // Not installed: a row naming it is not marked.
        assertFalse(EncryptedCalls.isEncrypted(context, "com.sms.app/com.sms.app.Line"))
        // Another key under the old name: not marked.
        pm.installPackage(android.content.pm.PackageInfo().apply {
            packageName = "com.sms.app"; signatures = arrayOf(android.content.pm.Signature("ffee"))
        })
        assertFalse(EncryptedCalls.isEncrypted(context, "com.sms.app/com.sms.app.Line"))
        // SMS signed as this app: its rows keep their mark; an unknown package never has it.
        pm.installPackage(android.content.pm.PackageInfo().apply { packageName = "com.yaz.sms"; signatures = ours })
        assertTrue(EncryptedCalls.isEncrypted(context, "com.yaz.sms/com.yaz.sms.call.Line"))
        assertFalse(EncryptedCalls.isEncrypted(context, "org.example.voip/org.example.voip.Line"))
    }

    // The old package still installed and signed as this app: its rows keep their mark.
    // https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/test/java/com/yaz/dialer/core/call/MissedCallNotifierTest.kt#L268-L291
    @Test
    fun oldPackageSignedAsThisApp_keepsItsMark() {
        val ours = arrayOf(android.content.pm.Signature("0123abcd"))
        val pm = shadowOf(context.packageManager)
        pm.getInternalMutablePackageInfo(context.packageName).signatures = ours
        pm.installPackage(android.content.pm.PackageInfo().apply { packageName = "com.sms.app"; signatures = ours })
        assertTrue(EncryptedCalls.isEncrypted(context, "com.sms.app/com.sms.app.Line"))
    }

    @Test
    fun noAccount_writesOneRow() {
        val call = ended(null, DisconnectCause.MISSED)
        assertFalse(EncryptedCalls.isLoggedSelfManaged(context, call))
        assertTrue(EncryptedCalls.log(context, call))
        assertEquals(1, callLogInserts().size)
    }
}
