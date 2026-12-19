package com.yaz.dialer.core.call

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Places a call through Telecom, as the phone app. Telecom picks the SIM
 * (asking through the call screen when there are two and no default),
 * handles emergency numbers, and hands the call back to the call screen.
 */
object Dialing {

    fun canCall(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /**
     * The codes a phone answers itself rather than calling: *#*#4636#*#*
     * and the like go to the app that listens for them, and *#06#, the
     * IMEI, which Android only shows to its own apps, opens About phone
     * where it is written. True when [number] was one of them.
     */
    fun special(context: Context, number: String): Boolean {
        val code = Regex("""\*#\*#(\d+)#\*#\*""").matchEntire(number)?.groupValues?.get(1)
        if (code != null) {
            return runCatching { context.getSystemService(TelephonyManager::class.java).sendDialerSpecialCode(code) }.isSuccess
        }
        if (number == "*#06#") {
            return runCatching {
                context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        }
        if (handleRegulatoryInfoDisplay(context, number)) return true
        return false
    }

    private const val MMI_REGULATORY_INFO_DISPLAY = "*#07#"

    /**
     * *#07#, the regulatory information, shown by Settings.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/dialpadview/SpecialCharSequenceMgr.java#handleRegulatoryInfoDisplay
     * (Apache-2.0). NEW_TASK added as *#06#'s start above: the context may be the application's.
     * not ported: handleChars and the other handlers of SpecialCharSequenceMgr (secret codes and *#06# are
     * above; ADN entries, PIN entry need the SIM's privileged access), LogUtil lines.
     */
    private fun handleRegulatoryInfoDisplay(context: Context, input: String): Boolean {
        if (input == MMI_REGULATORY_INFO_DISPLAY) {
            val showRegInfoIntent = Intent(Settings.ACTION_SHOW_REGULATORY_INFO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(showRegInfoIntent)
            } catch (e: ActivityNotFoundException) {
                // The model logs it and still answers true.
            }
            return true
        }
        return false
    }

    /**
     * False when the number is empty or the permission is missing. [extras] go to placeCall as LineageOS's
     * TelecomUtil.placeCall gives its call intent's extras (the account, the subject, the video state).
     * An emergency number, once placed (never delayed): its time recorded, so Screening lets every call through for
     * two days (EmergencyCallUtil), and a notice when Android's own Phone app, which shows that call, is turned off.
     */
    fun call(context: Context, number: String, extras: Bundle = Bundle()): Boolean {
        val dialable = MalformedNumberRectifier.rectify(number).filter { it.isDigit() || it in "+*#,;" }
        if (dialable.isEmpty() || !canCall(context)) return false
        // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/telecom/TelecomUtil.java#placeCall
        val placed = runCatching {
            try {
                context.getSystemService(TelecomManager::class.java)
                    .placeCall(Uri.fromParts("tel", dialable, null), extras)
                true
            } catch (e: SecurityException) {
                false
            }
        }.getOrDefault(false)
        if (placed && isEmergencyNumber(context, dialable)) {
            EmergencyCallUtil.recordLastEmergencyCallTime(context)
            if (SystemCallScreen.missing(context)) SystemCallScreen.setNotice()
        }
        return placed
    }

    /**
     * Calls the voicemail of the default SIM: Telecom knows its number, so
     * Dialer needs no access to the SIM for it.
     */
    fun voicemail(context: Context): Boolean {
        if (!canCall(context)) return false
        return runCatching {
            try {
                context.getSystemService(TelecomManager::class.java)
                    .placeCall(Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null), Bundle())
                true
            } catch (e: SecurityException) {
                false
            }
        }.getOrDefault(false)
    }
}
