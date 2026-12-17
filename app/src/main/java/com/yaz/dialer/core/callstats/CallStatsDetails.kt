/*
 * Copyright (C) 2011 The Android Open Source Project
 * Copyright (C) 2013 Android Open Kang Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Ported from LineageOS's Dialer:
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetails.java#CallStatsDetails
 */
package com.yaz.dialer.core.callstats

import android.net.Uri
import android.provider.CallLog.Calls
import android.telecom.PhoneAccountHandle
import kotlin.math.roundToInt

/**
 * Class to store statistical details for a given contact/number: CallStatsDetails, its counters and their sums, the
 * percentage of one type, a merge with another number's.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetails.java#CallStatsDetails
 * not ported: updateDisplayProperties (the screen names the number as Recents does: PhoneIndex, Numbers.format, "Private
 * number" for a hidden one; the display order and BidiFormatter's wrap are Compose's own text direction there)
 * not ported: isVoicemailNumber (no voicemail number is looked up for a statistic)
 * not ported: displayNumber (the screen's, as updateDisplayProperties)
 * not ported: sourceType (no outside lookup service, so never a business)
 * not ported: describeContents (the details go to a dialog of the same screen, never through a Parcel)
 * not ported: writeToParcel (the same)
 * not ported: createFromParcel (the same)
 * not ported: newArray (the same)
 * not ported: CREATOR (the same)
 */
class CallStatsDetails(
    number: CharSequence?,
    val numberPresentation: Int,
    val postDialDigits: String?,
    val accountHandle: PhoneAccountHandle?,
    info: ContactInfo?,
    val countryIso: String?,
    val geocode: String?,
    val date: Long
) {
    val number: String? = number?.toString()
    var formattedNumber: String? = null
    var name: String? = null
    var nameAlternative: String? = null
    var numberType: Int = 0
    var numberLabel: String? = null
    var contactUri: Uri? = null
    var photoUri: Uri? = null
    var photoId: Long = 0
    var inDuration: Long = 0
    var outDuration: Long = 0
    var incomingCount: Int = 0
    var outgoingCount: Int = 0
    var missedCount: Int = 0
    var blockedCount: Int = 0
    var displayName: String? = null

    init {
        reset()
        if (info != null) {
            updateFromInfo(info)
        }
    }

    fun updateFromInfo(info: ContactInfo) {
        this.displayName = info.name
        this.nameAlternative = info.nameAlternative
        this.name = info.name
        this.numberType = info.type
        this.numberLabel = info.label
        this.photoId = info.photoId
        this.photoUri = info.photoUri
        this.formattedNumber = info.formattedNumber
        this.contactUri = info.lookupUri
    }

    fun getFullDuration(): Long = inDuration + outDuration

    fun getTotalCount(): Int = incomingCount + outgoingCount + missedCount + blockedCount

    fun addTimeOrMissed(type: Int, time: Long) {
        when (type) {
            Calls.INCOMING_TYPE -> {
                incomingCount++
                inDuration += time
            }
            Calls.OUTGOING_TYPE -> {
                outgoingCount++
                outDuration += time
            }
            Calls.MISSED_TYPE -> missedCount++
            Calls.BLOCKED_TYPE -> blockedCount++
        }
    }

    fun getDurationPercentage(type: Int): Int {
        val duration = getRequestedDuration(type)
        return (duration.toFloat() * 100f / getFullDuration()).roundToInt()
    }

    fun getCountPercentage(type: Int): Int {
        val count = getRequestedCount(type)
        return (count.toFloat() * 100f / getTotalCount()).roundToInt()
    }

    fun getRequestedDuration(type: Int): Long = when (type) {
        Calls.INCOMING_TYPE -> inDuration
        Calls.OUTGOING_TYPE -> outDuration
        Calls.MISSED_TYPE -> missedCount.toLong()
        Calls.BLOCKED_TYPE -> blockedCount.toLong()
        else -> getFullDuration()
    }

    fun getRequestedCount(type: Int): Int = when (type) {
        Calls.INCOMING_TYPE -> incomingCount
        Calls.OUTGOING_TYPE -> outgoingCount
        Calls.MISSED_TYPE -> missedCount
        Calls.BLOCKED_TYPE -> blockedCount
        else -> getTotalCount()
    }

    fun mergeWith(other: CallStatsDetails) {
        this.inDuration += other.inDuration
        this.outDuration += other.outDuration
        this.incomingCount += other.incomingCount
        this.outgoingCount += other.outgoingCount
        this.missedCount += other.missedCount
        this.blockedCount += other.blockedCount
    }

    fun reset() {
        this.inDuration = 0
        this.outDuration = 0
        this.incomingCount = 0
        this.outgoingCount = 0
        this.missedCount = 0
        this.blockedCount = 0
    }
}
