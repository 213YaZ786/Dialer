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
 * Its isVoicemailNumber and doesAccountSupportCallSubject below, with their own links.
 */
class CallLogCache(private val context: Context) {

    private var hasCheckedForVideoAvailability = false
    private var videoAvailability = 0
    private val phoneAccountLabelCache: MutableMap<PhoneAccountHandle?, String?> = ArrayMap()
    private val phoneAccountColorCache: MutableMap<PhoneAccountHandle?, Int> = ArrayMap()
    private val phoneAccountCallWithNoteCache: MutableMap<PhoneAccountHandle?, Boolean> = ArrayMap()

    @Synchronized
    fun reset() {
        phoneAccountLabelCache.clear()
        phoneAccountColorCache.clear()
        phoneAccountCallWithNoteCache.clear()
        hasCheckedForVideoAvailability = false
        videoAvailability = 0
    }

    /**
     * Returns true if the given number is the number of the configured voicemail. To be able to mock-out this, it is
     * not a static method.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#isVoicemailNumber
     * not ported: getAccountLabel, getAccountColor, canRelyOnVideoPresence (already in this class, below)
     */
    @Synchronized
    fun isVoicemailNumber(accountHandle: PhoneAccountHandle?, number: CharSequence?): Boolean {
        if (TextUtils.isEmpty(number)) {
            return false
        }
        return TelecomUtil.isVoicemailNumber(context, accountHandle, number.toString())
    }

    /**
     * Whether the account a call log row came through can carry a call subject (Call with a note), asked of Telecom
     * once per account until reset.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/calllogcache/CallLogCache.java#doesAccountSupportCallSubject
     */
    @Synchronized
    fun doesAccountSupportCallSubject(accountHandle: PhoneAccountHandle?): Boolean {
        val cached = phoneAccountCallWithNoteCache[accountHandle]
        if (cached != null) {
            return cached
        } else {
            val supportsCallWithNote = PhoneAccountUtils.getAccountSupportsCallSubject(context, accountHandle)
            phoneAccountCallWithNoteCache[accountHandle] = supportsCallWithNote
            return supportsCallWithNote
        }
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
 * Its getAccountSupportsCallSubject below, with its own link.
 */
object PhoneAccountUtils {

    /**
     * Determine whether a phone account supports call subjects.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneAccountUtils.java#getAccountSupportsCallSubject
     * not ported: getAccountLabel, getAccountColor, getAccountOrNull (already in this object, below)
     */
    fun getAccountSupportsCallSubject(context: Context, accountHandle: PhoneAccountHandle?): Boolean {
        val account = TelecomUtil.getPhoneAccount(context, accountHandle)

        return account != null && account.hasCapabilities(PhoneAccount.CAPABILITY_CALL_SUBJECT)
    }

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

    /**
     * Return true if the number is the voicemail number of the account. The result is cached, both PhoneAccountHandle
     * and number, because multiple numbers might be mapped to true and comparing with getVoicemailNumber will not
     * suffice; the cache is not invalidated, so a voicemail number changed later is read wrong until the app restarts
     * (the model's own note: these events are rare).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#L64-L70
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#L229-L250
     */
    @SuppressLint("MissingPermission")
    fun isVoicemailNumber(context: Context, accountHandle: PhoneAccountHandle?, number: String): Boolean {
        if (TextUtils.isEmpty(number)) {
            return false
        }
        val cacheKey = Pair(accountHandle, number)
        isVoicemailNumberCache[cacheKey]?.let { return it }
        var result = false
        if (hasReadPhoneStatePermissions(context)) {
            result = runCatching { getTelecomManager(context).isVoiceMailNumber(accountHandle, number) }.getOrDefault(false)
        }
        isVoicemailNumberCache[cacheKey] = result
        return result
    }

    private val isVoicemailNumberCache: MutableMap<Pair<PhoneAccountHandle?, String>, Boolean> =
        java.util.concurrent.ConcurrentHashMap()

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
