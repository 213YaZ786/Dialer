package com.yaz.dialer.core.call

import android.content.Context
import androidx.core.os.UserManagerCompat
import com.yaz.dialer.data.settings.SettingsStore

/**
 * The warning that may be shown when users place an outgoing call to an international number while on Wifi
 * (Telecom's android.telephony.event.EVENT_NOTIFY_INTERNATIONAL_CALL_ON_WFC): LineageOS InCallUI's
 * InternationalCallOnWifiDialogFragment (Apache-2.0), its logic. The preference ALWAYS_SHOW_INTERNATIONAL_CALL_ON_WIFI_WARNING
 * is SettingsStore's alwaysShowInternationalCallOnWifiWarning, null while never written (SharedPreferences' default
 * argument: true for shouldShow, false for the checkbox). The dialog itself is the call screen's (CallDialogs.kt).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#shouldShow
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#onPositiveButtonClick
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#onNegativeButtonClick
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/telecomeventui/InternationalCallOnWifiDialogFragment.java#cancelCall
 * not ported: newInstance, ARG_CALL_ID (the call id rides in CallDialog), onCreateDialog (CallDialogs.kt draws it; its
 * IllegalStateException when shouldShow is false: CallStore only opens it after shouldShow), the LogUtil lines (the app
 * logs nothing of a call), InternationalCallOnWifiDialogActivity (a transparent activity for when the call screen is not
 * shown: the dialog waits in CallStore until the call screen shows, and goes with its call, as the activity's
 * onDisconnect finishes it)
 */
object InternationalCallOnWifi {

    /**
     * Returns true if the dialog should be shown: never while the user is locked, else the preference, true by default.
     */
    fun shouldShow(context: Context, settings: SettingsStore): Boolean {
        if (!UserManagerCompat.isUserUnlocked(context)) {
            return false
        }
        return settings.current.alwaysShowInternationalCallOnWifiWarning ?: true
    }

    /** The checkbox's first state, onCreateDialog's read: the default is false, so the first time it is unchecked. */
    fun alwaysWarn(settings: SettingsStore): Boolean = settings.current.alwaysShowInternationalCallOnWifiWarning ?: false

    fun onPositiveButtonClick(settings: SettingsStore, alwaysWarn: Boolean, callList: CallStore, callId: Int) {
        settings.update { it.copy(alwaysShowInternationalCallOnWifiWarning = alwaysWarn) }
        continueCall(callList, callId)
    }

    fun onNegativeButtonClick(settings: SettingsStore, alwaysWarn: Boolean, callList: CallStore, callId: Int) {
        settings.update { it.copy(alwaysShowInternationalCallOnWifiWarning = alwaysWarn) }
        cancelCall(callList, callId)
    }

    // The call goes on: the dialog closes (the activity's finish).
    private fun continueCall(callList: CallStore, callId: Int) {
        callList.onDialogDismissed()
    }

    private fun cancelCall(callList: CallStore, callId: Int) {
        val call = callList.getCallById(callId)
        // Call destroyed before the dialog is closed: nothing to disconnect.
        call?.disconnect()
        callList.onDialogDismissed()
    }
}
