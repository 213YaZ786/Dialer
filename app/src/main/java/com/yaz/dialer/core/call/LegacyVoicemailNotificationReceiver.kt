package com.yaz.dialer.core.call

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.telecom.PhoneAccountHandle
import android.telephony.TelephonyManager
import androidx.core.content.IntentCompat

/**
 * Receives TelephonyManager.ACTION_SHOW_VOICEMAIL_NOTIFICATION and forwards to LegacyVoicemailNotifier. Legacy
 * voicemail is the traditional, non-visual, dial-in voicemail. LineageOS Dialer (Apache-2.0, The Android Open Source
 * Project, The LineageOS Project):
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/voicemail/LegacyVoicemailNotificationReceiver.java#onReceive
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/voicemail/LegacyVoicemailNotificationReceiver.java#setDismissed
 * The model's PerAccountSharedPreferences (its key "phone_account_dependent_" + key + "_" + the handle's id) over a
 * plain SharedPreferences of the device-protected storage, as ScreeningPrefs keeps its copy: the receiver is direct
 * boot aware, a voicemail can arrive before the first unlock.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/common/PerAccountSharedPreferences.java#getKey
 * Exported behind MODIFY_PHONE_STATE (the manifest), as MissedCallReceiver: only the phone process sends it.
 * not ported: VoicemailClient.ACTION_SHOW_LEGACY_VOICEMAIL, EXTRA_IS_LEGACY_MODE and the isActivated check (Dialer
 * has no visual voicemail client); LogUtil lines (no personal data in logs).
 */
class LegacyVoicemailNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (TelephonyManager.ACTION_SHOW_VOICEMAIL_NOTIFICATION != intent.action) {
            return
        }

        val phoneAccountHandle = IntentCompat.getParcelableExtra(
            intent,
            TelephonyManager.EXTRA_PHONE_ACCOUNT_HANDLE,
            PhoneAccountHandle::class.java
        ) ?: return
        var count = intent.getIntExtra(TelephonyManager.EXTRA_NOTIFICATION_COUNT, -1)

        val isRefresh = intent.getBooleanExtra(EXTRA_IS_REFRESH, false)
        val preferences = getSharedPreferences(context)
        if (isRefresh) {
            if (preferences.getBoolean(getKey(phoneAccountHandle, LEGACY_VOICEMAIL_DISMISSED), false)) {
                // notification dismissed, ignoring refresh
                return
            }
        } else {
            setDismissed(context, phoneAccountHandle, false)
        }

        if (count == -1) {
            // Carrier might not send voicemail count. Missing extra means there are unknown numbers of voicemails (One
            // or more). Treat it as 1 so the generic version will be shown. ("Voicemail" instead of "X voicemails")
            count = 1
        }

        if (count == 0) {
            LegacyVoicemailNotifier.cancelNotification(context, phoneAccountHandle)
            return
        }

        val voicemailNumber = intent.getStringExtra(TelephonyManager.EXTRA_VOICEMAIL_NUMBER)
        val callVoicemailIntent = IntentCompat.getParcelableExtra(
            intent,
            TelephonyManager.EXTRA_CALL_VOICEMAIL_INTENT,
            PendingIntent::class.java
        )
        val voicemailSettingIntent = IntentCompat.getParcelableExtra(
            intent,
            TelephonyManager.EXTRA_LAUNCH_VOICEMAIL_SETTINGS_INTENT,
            PendingIntent::class.java
        )

        LegacyVoicemailNotifier.showNotification(
            context,
            phoneAccountHandle,
            count,
            voicemailNumber,
            callVoicemailIntent,
            voicemailSettingIntent,
            isRefresh
        )
    }

    companion object {
        private const val LEGACY_VOICEMAIL_DISMISSED = "legacy_voicemail_dismissed"

        /** TelephonyManagerCompat.EXTRA_IS_REFRESH, hidden in Android's TelephonyManager. */
        internal const val EXTRA_IS_REFRESH = "android.telephony.extra.IS_REFRESH"

        private const val FILE = "legacy_voicemail"

        fun setDismissed(context: Context, phoneAccountHandle: PhoneAccountHandle, dismissed: Boolean) {
            getSharedPreferences(context)
                .edit()
                .putBoolean(getKey(phoneAccountHandle, LEGACY_VOICEMAIL_DISMISSED), dismissed)
                .apply()
        }

        private fun getSharedPreferences(context: Context): SharedPreferences =
            context.createDeviceProtectedStorageContext().getSharedPreferences(FILE, Context.MODE_PRIVATE)

        // PerAccountSharedPreferences#getKey
        private fun getKey(phoneAccountHandle: PhoneAccountHandle, key: String): String =
            "phone_account_dependent_" + key + "_" + phoneAccountHandle.id
    }
}
