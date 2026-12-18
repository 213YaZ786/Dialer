package com.yaz.dialer.core.call

import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.text.TextUtils
import android.net.Uri
import com.yaz.dialer.data.calllog.CallLogCache
import com.yaz.dialer.feature.dialpad.CallIntentBuilder
import com.yaz.dialer.feature.dialpad.CallUtil
import com.yaz.dialer.feature.dialpad.getDefaultOutgoingPhoneAccount
import com.yaz.dialer.feature.recents.canPlaceCallsTo

/**
 * Whether a video call can be offered for a number: LineageOS Dialer's CallLogListItemViewHolder (Apache-2.0, The
 * Android Open Source Project), bindActionButtons' video call button. Hidden for an emergency number and for a
 * voicemail from no dialable number (their early returns), for a number that cannot be called (CallbackActionHelper's
 * NONE); for a voice callback, shown when CallUtil.isVideoEnabled and either a carrier video call was placed in the
 * row over the default account's service (hasPlacedCarrierVideoCall) or the contact's carrier presence says the number
 * takes one while the SIM can rely on it (canSupportCarrierVideoCall).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#bindActionButtons
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#hasPlacedCarrierVideoCall
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#canSupportCarrierVideoCall
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#isFullyUndialableVoicemail
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#hasDialableChar
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/CallbackActionHelper.java#getCallbackAction
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isEmergencyNumber
 * not ported: bindActionButtons (its video call button steps are this function's), the view holder's other action
 * buttons (call, message, add contact, block, details, share, voicemail playback: the app's menus have their own), the
 * Duo and Lightbringer branches (Google's closed video app), the IMS_VIDEO primary action swap (the card's button
 * always places a voice call, so a video callback is offered here whatever the last call was), logging and impressions
 *
 * [isVideoShown] is the row's call type icons' video (any call of the group with FEATURES_VIDEO, getCallFeatures),
 * [accountHandle] the row's account, [isVoicemail] a voicemail row; a person without a call log row gives false and null.
 */
internal fun isVideoCallButtonVisible(
    context: Context,
    number: String,
    hidden: Boolean,
    isVideoShown: Boolean,
    accountHandle: PhoneAccountHandle?,
    callLogCache: CallLogCache,
    isVoicemail: Boolean = false
): Boolean {
    val canPlaceCallToNumber = canPlaceCallsTo(number, hidden)

    // For an emergency number, show "Call details" only.
    if (isEmergencyNumber(context, number)) {
        return false
    }

    if (isFullyUndialableVoicemail(isVoicemail, number)) {
        return false
    }

    // CallbackActionHelper's NONE for an empty number: no call button, no video call button.
    if (TextUtils.isEmpty(number) || !canPlaceCallToNumber) {
        return false
    }

    // For a voice call, set the secondary callback action to be an IMS video call if it is available.
    if (!CallUtil.isVideoEnabled(context)) {
        return false
    }
    val defaultPhoneAccountHandle = getDefaultOutgoingPhoneAccount(context, PhoneAccount.SCHEME_TEL)
    if (hasPlacedCarrierVideoCall(isVideoShown, accountHandle, defaultPhoneAccountHandle)) {
        return true
    }
    // The contact's carrier presence is read only when the SIM can rely on it, as the model's canSupportCarrierVideoCall
    // asks canRelyOnVideoPresence before it reads info.carrierPresence.
    return callLogCache.canRelyOnVideoPresence() && canSupportCarrierVideoCall(callLogCache, getCarrierPresence(context, number))
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#hasPlacedCarrierVideoCall */
internal fun hasPlacedCarrierVideoCall(
    isVideoShown: Boolean,
    accountHandle: PhoneAccountHandle?,
    defaultPhoneAccountHandle: PhoneAccountHandle?
): Boolean {
    if (!isVideoShown) {
        return false
    }
    if (accountHandle == null) {
        return false
    }
    if (defaultPhoneAccountHandle == null) {
        return false
    }
    return accountHandle.componentName == defaultPhoneAccountHandle.componentName
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#canSupportCarrierVideoCall */
internal fun canSupportCarrierVideoCall(callLogCache: CallLogCache, carrierPresence: Int): Boolean =
    callLogCache.canRelyOnVideoPresence() && (carrierPresence and Phone.CARRIER_PRESENCE_VT_CAPABLE) != 0

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#isFullyUndialableVoicemail */
private fun isFullyUndialableVoicemail(isVoicemail: Boolean, number: String): Boolean {
    if (isVoicemail) {
        if (!hasDialableChar(number)) {
            return true
        }
    }
    return false
}

/** https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogListItemViewHolder.java#hasDialableChar */
private fun hasDialableChar(number: CharSequence?): Boolean {
    if (TextUtils.isEmpty(number)) {
        return false
    }
    for (c in number.toString().toCharArray()) {
        if (PhoneNumberUtils.isDialable(c)) {
            return true
        }
    }
    return false
}

/**
 * PhoneNumberHelper's isEmergencyNumber; a phone without telephony answers no.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumberutil/PhoneNumberHelper.java#isEmergencyNumber
 */
internal fun isEmergencyNumber(context: Context, number: String): Boolean =
    runCatching { context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) }.getOrNull() == true

/**
 * The contact's carrier presence for [number]: LineageOS Dialer's ContactInfoHelper fillAdditionalContactInfo, its
 * Phone.CONTENT_FILTER_URI query over PhoneQuery's ADDITIONAL_CONTACT_INFO_PROJECTION, the first row's
 * CARRIER_PRESENCE; 0 when nothing is found or the contacts cannot be read.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/ContactInfoHelper.java#fillAdditionalContactInfo
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/phonenumbercache/PhoneQuery.java#ADDITIONAL_CONTACT_INFO_PROJECTION
 * not ported: fillAdditionalContactInfo (its query is this function's, returning the presence instead of filling a
 * ContactInfo), its nameAlternative (the app's names are the primary ones, as PhoneBook reads them)
 * not ported: PHONE_LOOKUP_PROJECTION, getPhoneLookupProjection, DISPLAY_NAME_ALTERNATIVE_PROJECTION and their indexes
 * (the contact's lookup: PhoneBook reads names and photos)
 */
internal fun getCarrierPresence(context: Context, number: String?): Int {
    if (number == null) {
        return 0
    }
    val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(number))
    return runCatching {
        context.contentResolver.query(uri, ADDITIONAL_CONTACT_INFO_PROJECTION, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) 0 else cursor.getInt(ADDITIONAL_CONTACT_INFO_CARRIER_PRESENCE)
        }
    }.getOrNull() ?: 0
}

private val ADDITIONAL_CONTACT_INFO_PROJECTION = arrayOf(Phone.DISPLAY_NAME_ALTERNATIVE, Phone.CARRIER_PRESENCE)
private const val ADDITIONAL_CONTACT_INFO_CARRIER_PRESENCE = 1

/**
 * A video call to [number]: the dialpad's placeCall with isVideoCall true, CallIntentBuilder's setIsVideoCall giving
 * the video state in the extras Dialing.call hands to Telecom. False when the number is empty or the call permission
 * is missing, as Dialing.call.
 * https://raw.githubusercontent.com/213YaZ786/Dialer/main/app/src/main/java/com/yaz/dialer/feature/dialpad/DialpadScreen.kt#placeCall
 * not ported: placeCall's position (the search's ranking, for the model's logging) and its onClose (no dialpad here)
 */
internal fun placeVideoCall(context: Context, number: String): Boolean =
    Dialing.call(context, number, CallIntentBuilder().setIsVideoCall(true).build())
