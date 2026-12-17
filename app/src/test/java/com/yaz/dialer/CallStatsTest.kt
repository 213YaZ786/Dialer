package com.yaz.dialer

import android.app.Application
import android.database.MatrixCursor
import android.provider.CallLog.Calls
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.core.callstats.CallStatsAdapter
import com.yaz.dialer.core.callstats.CallStatsDetails
import com.yaz.dialer.core.callstats.CallStatsQuery
import com.yaz.dialer.core.callstats.CallStatsQueryHandler
import com.yaz.dialer.core.callstats.DoubleDatePickerDialog
import com.yaz.dialer.feature.callstats.CALL_TYPE_ALL
import com.yaz.dialer.feature.callstats.getDurationString
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The call statistics as LineageOS's Dialer computes them, on Android's own classes (Robolectric): processData's
 * grouping by number with PhoneNumberUtils.compare and mergeItemsByNumber, CallStatsDetails' counters and percentages,
 * the adapter's total, filter (value above 0) and both sorts, DoubleDatePickerDialog's quick ranges on a fixed clock.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsQueryHandler.java#processData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsDetails.java#CallStatsDetails
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/CallStatsAdapter.java#updateDisplayedData
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/callstats/DoubleDatePickerDialog.java#DoubleDatePickerDialog
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CallStatsTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    private var nextId = 1L

    /** A cursor of the model's projection, its rows sorted by number as the query asks (NUMBER ASC). */
    private fun cursor(vararg rows: Triple<String, Int, Long>): MatrixCursor {
        val c = MatrixCursor(CallStatsQuery._PROJECTION)
        rows.sortedBy { it.first }.forEach { (number, type, duration) ->
            c.addRow(
                arrayOf<Any?>(
                    nextId++, number, 1_700_000_000_000L, duration, type, "FR", null, null, 0, null, null, null, null,
                    0L, null, Calls.PRESENTATION_ALLOWED, null, null, ""
                )
            )
        }
        return c
    }

    private fun details(incoming: Long = 0, outgoing: Long = 0, missed: Int = 0, blocked: Int = 0, number: String = "1") =
        CallStatsDetails(number, Calls.PRESENTATION_ALLOWED, null, null, null, null, null, 0).apply {
            if (incoming > 0) addTimeOrMissed(Calls.INCOMING_TYPE, incoming)
            if (outgoing > 0) addTimeOrMissed(Calls.OUTGOING_TYPE, outgoing)
            repeat(missed) { addTimeOrMissed(Calls.MISSED_TYPE, 0) }
            repeat(blocked) { addTimeOrMissed(Calls.BLOCKED_TYPE, 0) }
        }

    @Test
    fun numbersWrittenDifferentlyAreOne() {
        val result = CallStatsQueryHandler.processData(
            cursor(
                Triple("+33612345678", Calls.INCOMING_TYPE, 60),
                Triple("06 12 34 56 78", Calls.OUTGOING_TYPE, 120),
                Triple("0612345678", Calls.MISSED_TYPE, 7),
                Triple("+4915112345678", Calls.INCOMING_TYPE, 30)
            )
        ).values
        assertEquals(2, result.size)
        val french = result.first { it.getTotalCount() == 3 }
        assertEquals(1, french.incomingCount)
        assertEquals(1, french.outgoingCount)
        assertEquals(1, french.missedCount)
        assertEquals(60L, french.inDuration)
        assertEquals(120L, french.outDuration)
        // A missed call adds no duration, whatever the log says.
        assertEquals(180L, french.getFullDuration())
        val german = result.first { it.getTotalCount() == 1 }
        assertEquals(30L, german.inDuration)
    }

    @Test
    fun sipAddressesCompareAsAddresses() {
        val result = CallStatsQueryHandler.processData(
            cursor(
                Triple("alice@Example.org", Calls.INCOMING_TYPE, 10),
                Triple("alice@example.ORG", Calls.OUTGOING_TYPE, 20),
                Triple("bob@example.org", Calls.INCOMING_TYPE, 5)
            )
        ).values
        assertEquals(2, result.size)
        assertTrue(result.any { it.getFullDuration() == 30L })
    }

    @Test
    fun skippedRowsNeverCount() {
        val c = cursor(Triple("3919", Calls.OUTGOING_TYPE, 300), Triple("0612345678", Calls.INCOMING_TYPE, 40))
        // Sorted by number, the helpline's row comes second: the last id given.
        val helplineId = nextId - 1
        val result = CallStatsQueryHandler.processData(c, setOf(helplineId)).values
        assertEquals(1, result.size)
        assertEquals(40L, result.single().getFullDuration())
    }

    @Test
    fun countersPerType() {
        val d = details(incoming = 90, outgoing = 30, missed = 2, blocked = 1)
        d.addTimeOrMissed(Calls.MISSED_TYPE, 45)
        assertEquals(1, d.incomingCount)
        assertEquals(1, d.outgoingCount)
        assertEquals(3, d.missedCount)
        assertEquals(1, d.blockedCount)
        assertEquals(6, d.getTotalCount())
        assertEquals(120L, d.getFullDuration())
        assertEquals(90L, d.getRequestedDuration(Calls.INCOMING_TYPE))
        assertEquals(30L, d.getRequestedDuration(Calls.OUTGOING_TYPE))
        // The model's getRequestedDuration counts missed and blocked calls (they have no duration).
        assertEquals(3L, d.getRequestedDuration(Calls.MISSED_TYPE))
        assertEquals(1L, d.getRequestedDuration(Calls.BLOCKED_TYPE))
        assertEquals(120L, d.getRequestedDuration(CALL_TYPE_ALL))
        assertEquals(6, d.getRequestedCount(CALL_TYPE_ALL))
    }

    @Test
    fun percentages() {
        val d = details(incoming = 90, outgoing = 30, missed = 1, blocked = 1)
        assertEquals(75, d.getDurationPercentage(Calls.INCOMING_TYPE))
        assertEquals(25, d.getDurationPercentage(Calls.OUTGOING_TYPE))
        assertEquals(25, d.getCountPercentage(Calls.MISSED_TYPE))
        assertEquals(100, d.getCountPercentage(CALL_TYPE_ALL))
    }

    @Test
    fun mergeAndReset() {
        val a = details(incoming = 10, missed = 1)
        a.mergeWith(details(outgoing = 20, blocked = 2))
        assertEquals(30L, a.getFullDuration())
        assertEquals(5, a.getTotalCount())
        a.reset()
        assertEquals(0L, a.getFullDuration())
        assertEquals(0, a.getTotalCount())
    }

    @Test
    fun totalFilterAndSorts() {
        val long = details(incoming = 3600, number = "1")
        val many = details(outgoing = 60, missed = 5, number = "2")
        val missedOnly = details(missed = 1, number = "3")
        val adapter = CallStatsAdapter()
        adapter.updateData(
            listOf(long, many, missedOnly).associateBy { com.yaz.dialer.core.callstats.ContactInfo(number = it.number) },
            -1, -1
        )
        // The running total.
        assertEquals(3660L, adapter.mTotalItem.getFullDuration())
        assertEquals(8, adapter.mTotalItem.getTotalCount())

        // By duration: a number without a duration is left out (value above 0), the longest first.
        adapter.updateDisplayedData(CALL_TYPE_ALL, true)
        assertEquals(listOf(long, many), adapter.mShownItems.toList())

        // By count: every number with a call, the most calls first.
        adapter.updateDisplayedData(CALL_TYPE_ALL, false)
        assertEquals(listOf(many, long, missedOnly), adapter.mShownItems.toList())

        // One type: only the numbers with a call of that type.
        adapter.updateDisplayedData(Calls.INCOMING_TYPE, false)
        assertEquals(listOf(long), adapter.mShownItems.toList())
        adapter.updateDisplayedData(Calls.MISSED_TYPE, true)
        assertEquals(listOf(many, missedOnly), adapter.mShownItems.toList())
    }

    @Test
    fun quickRangesOnAFixedClock() {
        val zone = ZoneId.of("Europe/Paris")
        val tz = TimeZone.getTimeZone(zone)
        val now = ZonedDateTime.of(2026, 12, 17, 15, 30, 45, 123_000_000, zone).toInstant().toEpochMilli()
        // The model keeps the clock's milliseconds in a picker's day (its Calendar is the current time, the hour,
        // minute and second set to 0), and the end of the day is a day less a millisecond after it.
        fun start(y: Int, m: Int, d: Int) = ZonedDateTime.of(y, m, d, 0, 0, 0, 123_000_000, zone).toInstant().toEpochMilli()
        val end = start(2026, 12, 17) + 24L * 60 * 60 * 1000 - 1

        val expected = listOf(
            start(2026, 12, 1), // current month
            start(2026, 10, 1), // current quarter
            start(2026, 1, 1), // current year
            start(2026, 12, 10), // last week
            start(2026, 11, 17), // last month
            start(2026, 9, 17), // last quarter
            start(2025, 12, 17) // last year
        )
        assertEquals(DoubleDatePickerDialog.QUICKSELECTION_ENTRIES.size, expected.size)
        expected.forEachIndexed { pos, from ->
            assertEquals("quick selection $pos", from to end, DoubleDatePickerDialog.onItemSelected(pos, now, tz))
        }
    }

    @Test
    fun durations() {
        val res = context.resources
        assertEquals("1 hr 2 mins 5 secs", getDurationString(res, 3725, true))
        assertEquals("1 hr 2 mins", getDurationString(res, 3725, false))
        assertEquals("45 secs", getDurationString(res, 45, true))
        assertEquals("1 min", getDurationString(res, 45, false))
        assertEquals("0 mins", getDurationString(res, 10, false))
        // 59 minutes and 45 seconds round to one hour, never "1 hr 60 mins".
        assertEquals("1 hr", getDurationString(res, 3585, false))
    }
}
