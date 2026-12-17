package com.yaz.dialer.core.call

import android.content.ContentValues
import android.content.Context
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import com.yaz.dialer.core.dial.Sisters

/**
 * Calls over the messaging app's end-to-end encrypted line. Android writes
 * such calls into its call history when the line's account asks it to
 * (EXTRA_LOG_SELF_MANAGED_CALLS); when it does not, the call history's
 * owner, this app, writes them in when they end, marked with the line they
 * took. Either way the missed notice is this app's: Telecom leaves it to
 * the app for a self-managed call.
 */
object EncryptedCalls {

    /** A call of the line of our SMS, not of an app that only has a package name like it. */
    fun isEncrypted(context: Context, call: Call): Boolean =
        call.details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED) &&
            isLine(context, call.details.accountHandle?.componentName?.packageName)

    /**
     * The log's mark of a call that went over the encrypted line: SMS's package, or its old one, installed and signed
     * as this app (isLine); a name alone never counts, any app can take a free package name.
     */
    fun isEncrypted(context: Context, componentName: String?): Boolean {
        val pkg = componentName?.substringBefore('/') ?: return false
        return isLine(context, pkg)
    }

    // The package must be SMS's (or its old one) and signed as this app, as PackageManager.checkSignatures
    // (https://developer.android.com/reference/android/content/pm/PackageManager#checkSignatures(java.lang.String,%20java.lang.String)),
    // through the phone kit's Sisters; the old package, not one of Sisters' names, by the same comparison.
    private fun isLine(context: Context, pkg: String?): Boolean {
        if (pkg == null) return false
        if (pkg in Sisters.packages("sms")) return Sisters.isOurs(context, pkg)
        if (pkg != OLD_PACKAGE) return false
        return runCatching {
            context.packageManager.checkSignatures(context.packageName, pkg) == android.content.pm.PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
    }

    /**
     * Whether Telecom writes this call into the call log itself: managed calls always, a self-managed call only when
     * its PhoneAccount carries EXTRA_LOG_SELF_MANAGED_CALLS and its handle is a tel: or sip: one.
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/Call.java#isLoggedSelfManaged
     * The account is read through TelecomManager.getPhoneAccount (Telecom's getPhoneAccountUnchecked is its own);
     * refused to this app (SecurityException), it reads as not logged, so Dialer writes the row.
     */
    fun isLoggedSelfManaged(context: Context, call: Call): Boolean {
        val details = call.details
        if (!details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)) {
            // Managed calls are always logged.
            return true
        }
        val targetPhoneAccount = details.accountHandle ?: return false
        val phoneAccount = try {
            context.getSystemService(TelecomManager::class.java)?.getPhoneAccount(targetPhoneAccount)
        } catch (_: SecurityException) {
            null
        } ?: return false
        // No point in logging a null-handle call. Some self-managed calls will have this.
        val handle = details.handle ?: return false
        if (PhoneAccount.SCHEME_SIP != handle.scheme && PhoneAccount.SCHEME_TEL != handle.scheme) {
            // Can't log schemes other than SIP or TEL for now.
            return false
        }
        return phoneAccount.extras?.getBoolean(PhoneAccount.EXTRA_LOG_SELF_MANAGED_CALLS, false) == true
    }

    /**
     * The call log type Telecom gives a disconnected call it logs, as its call log's state listener chooses it.
     * https://raw.githubusercontent.com/LineageOS/android_packages_services_Telecomm/lineage-23.0/src/com/android/server/telecom/CallLogManager.java#onCallStateChanged
     * not ported: onCallStateChanged's isNewlyDisconnected test (a call reaching onCallRemoved has ended) and its
     * logCall with showNotification (Telecom writes the row and leaves a self-managed call's notice to the app).
     * not ported: shouldLogDisconnectedCall's select-account, conference, do-not-log extra, canceled, external-call
     * and IMS-merged branches (Telecom's own, not a dialer's: an encrypted call is none of them).
     */
    private fun telecomLogType(details: Call.Details): Int {
        val disconnectCause = details.disconnectCause?.code ?: DisconnectCause.UNKNOWN
        return if (details.callDirection != Call.Details.DIRECTION_INCOMING) {
            Calls.OUTGOING_TYPE
        } else if (disconnectCause == DisconnectCause.MISSED) {
            Calls.MISSED_TYPE
        } else if (disconnectCause == DisconnectCause.ANSWERED_ELSEWHERE) {
            Calls.ANSWERED_EXTERNALLY_TYPE
        } else if (disconnectCause == DisconnectCause.REJECTED) {
            Calls.REJECTED_TYPE
        } else {
            Calls.INCOMING_TYPE
        }
    }

    /**
     * The call, ended, into Android's call history; true when it was missed. When Telecom logs it (the line asks),
     * nothing is written here and the answer follows the type Telecom gives its row.
     */
    fun log(context: Context, call: Call): Boolean {
        if (isLoggedSelfManaged(context, call)) return telecomLogType(call.details) == Calls.MISSED_TYPE
        val details = call.details
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        val answered = details.connectTimeMillis > 0
        val type = when {
            !incoming -> Calls.OUTGOING_TYPE
            answered -> Calls.INCOMING_TYPE
            details.disconnectCause?.code == DisconnectCause.REJECTED -> Calls.REJECTED_TYPE
            else -> Calls.MISSED_TYPE
        }
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val values = ContentValues().apply {
            put(Calls.NUMBER, number)
            put(Calls.TYPE, type)
            put(Calls.DATE, details.creationTimeMillis)
            put(Calls.DURATION, if (answered) (System.currentTimeMillis() - details.connectTimeMillis) / 1000 else 0L)
            put(Calls.NEW, if (type == Calls.MISSED_TYPE) 1 else 0)
            put(Calls.NUMBER_PRESENTATION, Calls.PRESENTATION_ALLOWED)
            details.accountHandle?.let {
                put(Calls.PHONE_ACCOUNT_COMPONENT_NAME, it.componentName.flattenToString())
                put(Calls.PHONE_ACCOUNT_ID, it.id)
            }
        }
        runCatching { context.contentResolver.insert(Calls.CONTENT_URI, values) }
        return type == Calls.MISSED_TYPE
    }

    /** SMS before its move: calls it logged then keep their mark. */
    private const val OLD_PACKAGE = "com.sms.app"
}
