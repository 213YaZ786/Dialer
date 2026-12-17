package com.yaz.dialer.core.calllog

import com.yaz.dialer.core.dial.Person

/** Someone called often, saved or not. */
data class Frequent(val number: String, val person: Person?, val calls: Int)

object Frequents {

    /**
     * The numbers talked with most over the last [days] days, calls that
     * were answered either way; favourites are left out, they have their
     * own place. Only calls after [clearedAt] count, the time the user last cleared the list: LineageOS's
     * ClearFrequentsDialog deletes ContactsContract's DataUsageFeedback.DELETE_USAGE_URI, a usage table Android no
     * longer feeds; Dialer's frequents come from the call log, so the clear is a starting time and the call history
     * itself is never touched.
     * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/ClearFrequentsDialog.java#onCreateDialog
     */
    fun of(calls: List<CallEntry>, people: List<Person>, now: Long, days: Int = 60, limit: Int = 6, clearedAt: Long = 0): List<Frequent> {
        val since = maxOf(now - days * 86_400_000L, clearedAt)
        val counted = calls
            .filter { it.date >= since && !it.hidden && it.duration > 0 && (it.kind == CallKind.INCOMING || it.kind == CallKind.OUTGOING) }
            .groupBy { it.key.removePrefix("+").takeLast(9) }
            .map { (_, group) -> group }
            .sortedByDescending { it.size }
        return counted.mapNotNull { group ->
            val number = group.first().number
            val person = people.firstOrNull { p -> p.numbers.any { CallGrouping.sameDigits(it.digits, group.first().key) } }
            if (person?.starred == true) null else Frequent(number, person, group.size)
        }.filter { it.calls >= 2 }.take(limit)
    }
}
