package com.yaz.dialer.core.calllog

import com.yaz.dialer.core.dial.T9
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What happened to a call, in the words the list needs. */
enum class CallKind { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, VOICEMAIL }

/** One line of Android's call log. */
data class CallEntry(
    val id: Long,
    /** As the log has it, empty when the number was hidden. */
    val number: String,
    /** The name saved in the log when the call happened, if any. */
    val cachedName: String?,
    val kind: CallKind,
    /** When the call started, epoch milliseconds. */
    val date: Long,
    /** Seconds spoken, 0 for a call that was not answered. */
    val duration: Long,
    /** A missed call the user has not seen yet. */
    val isNew: Boolean,
    /** The city or country Android tells from the number, without any network. */
    val location: String?,
    /** Hidden, payphone or unknown: no number to call back. */
    val hidden: Boolean,
    /** Over the messaging app's end-to-end encrypted line. */
    val encrypted: Boolean = false,
    /** For a blocked call: why Android's call log says it was (CallLog.Calls.BLOCK_REASON_*), 0 when not blocked. */
    val blockReason: Int = 0,
    /** For a call a screening app turned away: its package (CALL_SCREENING_COMPONENT_NAME), else null. */
    val screenedBy: String? = null,
    // The call's account, its features and the number it came through, as LineageOS's PhoneCallDetails keeps them from
    // the call log's PHONE_ACCOUNT_COMPONENT_NAME, PHONE_ACCOUNT_ID, FEATURES and VIA_NUMBER (CallLogAdapter's loadData).
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/calllogutils/PhoneCallDetails.java#accountComponentName
    val accountComponentName: String? = null,
    val accountId: String? = null,
    val features: Int = 0,
    val viaNumber: String? = null
) {
    /** The digits, to compare numbers written differently. */
    val key: String get() = if (hidden) "hidden" else T9.clean(number)
}

/** Calls in a row with one number on one day: one line in Recents. */
data class CallGroup(val calls: List<CallEntry>) {
    val first: CallEntry get() = calls.first()
    val count: Int get() = calls.size
    val unseen: Boolean get() = calls.any { it.isNew && it.kind == CallKind.MISSED }
    /** The last three kinds, newest first, for the little arrows. */
    val kinds: List<CallKind> get() = calls.take(3).map { it.kind }
}

/** A day of calls under its heading. */
data class DaySection(val day: LocalDate, val groups: List<CallGroup>)

object CallGrouping {

    /**
     * Calls newest first, cut by day; on each day, calls following each
     * other with the same number fold into one line, as phones do.
     */
    fun sections(entries: List<CallEntry>, zone: ZoneId = ZoneId.systemDefault()): List<DaySection> {
        val days = LinkedHashMap<LocalDate, MutableList<CallGroup>>()
        var current: MutableList<CallEntry>? = null
        var currentDay: LocalDate? = null
        for (entry in entries.sortedByDescending(CallEntry::date)) {
            val day = Instant.ofEpochMilli(entry.date).atZone(zone).toLocalDate()
            val run = current
            // As LineageOS's addGroups, a call joins the group only over the same account and with the same assisted
            // dialing, so a group's account label and marks are each of its calls'.
            // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#addGroups
            // not ported: addGroups (its steps are this loop's), equalNumbers (sameNumber), areBothNotVoicemail, areBothNotBlocked, areBothBlocked, the callback actions and GroupCreator (Recents folds the calls of one number and day as they come)
            if (run != null && day == currentDay && sameNumber(run.last(), entry) &&
                isSameAccount(run.last().accountComponentName, entry.accountComponentName, run.last().accountId, entry.accountId) &&
                meetsAssistedDialingGroupingCriteria(run.last().features, entry.features)
            ) {
                run += entry
                continue
            }
            current = mutableListOf(entry)
            currentDay = day
            days.getOrPut(day) { mutableListOf() } += CallGroup(current)
        }
        return days.map { (day, groups) -> DaySection(day, groups) }
    }

    /** Equal digits, or the same last nine: 06 12… and +33 6 12… are one number. */
    fun sameNumber(a: CallEntry, b: CallEntry): Boolean {
        if (a.hidden || b.hidden) return a.hidden && b.hidden
        return sameDigits(a.key, b.key)
    }

    fun sameDigits(a: String, b: String): Boolean = T9.sameDigits(a, b)

    /**
     * TextUtils.equals of the two names and of the two ids, as Kotlin's == on two strings or nulls (the same test,
     * and it runs in the plain JVM tests, where Android's TextUtils answers false).
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#isSameAccount
     */
    private fun isSameAccount(name1: String?, name2: String?, id1: String?, id2: String?): Boolean =
        name1 == name2 && id1 == id2

    /**
     * Only group calls that were assisted dialed with other calls that were assisted dialed: the model's
     * TelephonyManagerCompat.FEATURES_ASSISTED_DIALING bit of both the same.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#meetsAssistedDialingGroupingCriteria
     */
    private fun meetsAssistedDialingGroupingCriteria(groupFeatures: Int, callFeatures: Int): Boolean {
        val groupAssisted = (groupFeatures and FEATURES_ASSISTED_DIALING)
        val callAssisted = (callFeatures and FEATURES_ASSISTED_DIALING)

        return groupAssisted == callAssisted
    }
}

/**
 * Indicates the call underwent Assisted Dialing; typically set as a feature available from the CallLog: LineageOS's
 * TelephonyManagerCompat.FEATURES_ASSISTED_DIALING.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/compat/telephony/TelephonyManagerCompat.java#L68-L72
 */
const val FEATURES_ASSISTED_DIALING: Int = 1 shl 4
