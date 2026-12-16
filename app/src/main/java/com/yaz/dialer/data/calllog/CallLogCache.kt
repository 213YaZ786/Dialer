package com.yaz.dialer.data.calllog

import android.Manifest.permission
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.text.TextUtils
import android.util.ArrayMap
import androidx.core.content.ContextCompat
import com.yaz.dialer.feature.dialpad.CallUtil

/**
 * Keeps a cache of recently made queries to the Telecom process, so Recents' rows ask Telecom once per account: LineageOS
 * Dialer's CallLogCache (Apache-2.0, The Android Open Source Project, The LineageOS Project), its account label and
 * colour per PhoneAccountHandle; cleared by [reset] when Recents pauses, as CallLogAdapter's pauseCache.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#getAccountLabel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#getAccountColor
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#reset
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#canRelyOnVideoPresence
 * not ported: isVoicemailNumber (Recents shows no voicemail line of its own), doesAccountSupportCallSubject (the
 * dialpad's Call with a note asks its account itself), phoneAccountCallWithNoteCache (doesAccountSupportCallSubject's)
 */
class CallLogCache(private val context: Context) {

    private var hasCheckedForVideoAvailability = false
    private var videoAvailability = 0
    private val phoneAccountLabelCache: MutableMap<PhoneAccountHandle?, String?> = ArrayMap()
    private val phoneAccountColorCache: MutableMap<PhoneAccountHandle?, Int> = ArrayMap()

    @Synchronized
    fun reset() {
        phoneAccountLabelCache.clear()
        phoneAccountColorCache.clear()
        hasCheckedForVideoAvailability = false
        videoAvailability = 0
    }

    /**
     * Returns `true` when the current sim supports checking video calling capabilities via the
     * ContactsContract.CommonDataKinds.Phone.CARRIER_PRESENCE column.
     */
    fun canRelyOnVideoPresence(): Boolean {
        if (!hasCheckedForVideoAvailability) {
            videoAvailability = CallUtil.getVideoCallingAvailability(context)
            hasCheckedForVideoAvailability = true
        }
        return (videoAvailability and CallUtil.VIDEO_CALLING_PRESENCE) != 0
    }

    /** Extract account label from PhoneAccount object. */
    @Synchronized
    fun getAccountLabel(accountHandle: PhoneAccountHandle?): String? {
        if (phoneAccountLabelCache.containsKey(accountHandle)) {
            return phoneAccountLabelCache[accountHandle]
        } else {
            val label = PhoneAccountUtils.getAccountLabel(context, accountHandle)
            phoneAccountLabelCache[accountHandle] = label
            return label
        }
    }

    /** Extract account color from PhoneAccount object. */
    @Synchronized
    fun getAccountColor(accountHandle: PhoneAccountHandle?): Int {
        val cached = phoneAccountColorCache[accountHandle]
        if (cached != null) {
            return cached
        } else {
            val color = PhoneAccountUtils.getAccountColor(context, accountHandle)
            phoneAccountColorCache[accountHandle] = color
            return color
        }
    }
}

/**
 * Methods to help extract PhoneAccount information from database and Telecomm sources: LineageOS Dialer's
 * PhoneAccountUtils (Apache-2.0, The Android Open Source Project).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneAccountUtils.java#getAccountLabel
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneAccountUtils.java#getAccountColor
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneAccountUtils.java#getAccountOrNull
 * not ported: getAccountSupportsCallSubject (doesAccountSupportCallSubject's, not ported above)
 */
object PhoneAccountUtils {

    /** Extract account label from PhoneAccount object. */
    fun getAccountLabel(context: Context, accountHandle: PhoneAccountHandle?): String? {
        val account = getAccountOrNull(context, accountHandle)
        if (account != null && account.label != null) {
            return account.label.toString()
        }
        return null
    }

    /** Extract account color from PhoneAccount object. */
    fun getAccountColor(context: Context, accountHandle: PhoneAccountHandle?): Int {
        val account = TelecomUtil.getPhoneAccount(context, accountHandle)

        // For single-sim devices the PhoneAccount will be NO_HIGHLIGHT_COLOR by default, so it is
        // safe to always use the account highlight color.
        return account?.highlightColor ?: PhoneAccount.NO_HIGHLIGHT_COLOR
    }

    /**
     * Retrieve the account metadata, but if the account does not exist or the device has only a
     * single registered and enabled account, return null.
     */
    private fun getAccountOrNull(context: Context, accountHandle: PhoneAccountHandle?): PhoneAccount? {
        if (TelecomUtil.getCallCapablePhoneAccounts(context).size <= 1) {
            return null
        }
        return TelecomUtil.getPhoneAccount(context, accountHandle)
    }
}

/**
 * Performs permission checks before calling into TelecomManager: the parts of LineageOS Dialer's TelecomUtil the
 * account label reads (Apache-2.0, The Android Open Source Project), with PermissionsUtil's READ_PHONE_STATE test.
 * The model hands Telecom a null handle and lets a refused call throw; here a missing handle has no account and a
 * call Telecom refuses reads as none, so a row of Recents never fails on it.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#getPhoneAccount
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#getCallCapablePhoneAccounts
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#L166-L190
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#getTelecomManager
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasReadPhoneStatePermissions
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/util/PermissionsUtil.java#hasPermission
 * not ported: composePhoneAccountHandle's userHandle overload (the call log's rows are the user's own)
 */
object TelecomUtil {

    fun getPhoneAccount(context: Context, handle: PhoneAccountHandle?): PhoneAccount? {
        if (handle == null) {
            return null
        }
        return runCatching { getTelecomManager(context).getPhoneAccount(handle) }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    fun getCallCapablePhoneAccounts(context: Context): List<PhoneAccountHandle> {
        if (hasReadPhoneStatePermissions(context)) {
            return runCatching { getTelecomManager(context).callCapablePhoneAccounts }.getOrNull() ?: ArrayList()
        }
        return ArrayList()
    }

    /** Compose PhoneAccountHandle object from component name and account id. */
    fun composePhoneAccountHandle(componentString: String?, accountId: String?): PhoneAccountHandle? {
        if (TextUtils.isEmpty(componentString) || TextUtils.isEmpty(accountId)) {
            return null
        }
        val componentName = ComponentName.unflattenFromString(componentString!!) ?: return null
        return PhoneAccountHandle(componentName, accountId!!)
    }

    private fun getTelecomManager(context: Context): TelecomManager = context.getSystemService(TelecomManager::class.java)

    private fun hasReadPhoneStatePermissions(context: Context): Boolean = hasPermission(context, permission.READ_PHONE_STATE)

    private fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
