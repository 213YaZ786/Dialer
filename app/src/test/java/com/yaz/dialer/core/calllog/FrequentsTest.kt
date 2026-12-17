package com.yaz.dialer.core.calllog

import com.yaz.dialer.core.dial.People
import com.yaz.dialer.core.dial.PhoneEntry
import com.yaz.dialer.core.dial.T9
import org.junit.Assert.assertEquals
import org.junit.Test

class FrequentsTest {

    private fun entry(id: Long, name: String, number: String, starred: Boolean = false) =
        PhoneEntry(id, name, number, T9.clean(number), null, starred)

    private val book = People.of(
        listOf(
            entry(1, "Joëlle Martin", "06 98 76 54 32"),
            entry(1, "Joëlle Martin", "01 23 45 67 89"),
            entry(2, "John Smith", "+33 6 12 34 56 78", starred = true)
        )
    )

    @Test
    fun frequentsSkipFavouritesAndSingleCalls() {
        val now = 1_000_000_000_000L
        fun call(id: Long, number: String) = CallEntry(id, number, null, CallKind.OUTGOING, now - id * 1000, 30, false, null, false)
        val calls = listOf(call(1, "0698765432"), call(2, "+33698765432"), call(3, "0612345678"), call(4, "0612345678"), call(5, "0700000000"))
        val frequents = Frequents.of(calls, book, now)
        assertEquals(1, frequents.size)
        assertEquals(1L, frequents.single().person?.id)
        assertEquals(2, frequents.single().calls)
    }

    // Requests.md point 82: the frequently called cleared count only the calls after the clear; the call log stays.
    // https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/contacts/common/dialog/ClearFrequentsDialog.java#onCreateDialog
    @Test
    fun frequentsCountOnlyCallsAfterTheClear() {
        val now = 1_000_000_000_000L
        fun call(id: Long, number: String, date: Long) = CallEntry(id, number, null, CallKind.OUTGOING, date, 30, false, null, false)
        val clearedAt = now - 10_000
        val calls = listOf(
            call(1, "0698765432", now - 20_000), call(2, "0698765432", now - 15_000),
            call(3, "0700000000", now - 5_000), call(4, "0700000000", now - 1_000)
        )
        val unchanged = Frequents.of(calls, book, now)
        assertEquals(unchanged, Frequents.of(calls, book, now, clearedAt = 0))
        assertEquals(setOf("0698765432", "0700000000"), unchanged.map { it.number }.toSet())
        val cleared = Frequents.of(calls, book, now, clearedAt = clearedAt)
        assertEquals(listOf("0700000000"), cleared.map { it.number })
        assertEquals(2, cleared.single().calls)
    }
}
