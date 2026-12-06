package com.yaz.dialer.feature.recents

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Requests.md point 30: Recents' day headers, CallLogGroupBuilder's getDayGroup over DateUtils' getDayDifference
 * (LineageOS Dialer, Apache-2.0): calendar days in the phone's zone, never 24-hour spans.
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/dialer/app/calllog/CallLogGroupBuilder.java#getDayGroup
 */
class DayGroupTest {

    private val paris = ZoneId.of("Europe/Paris")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun at(zone: ZoneId, y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val now = at(paris, 2026, 12, 3, 12)

    @Test
    fun sameDayIsToday() {
        assertEquals(DAY_GROUP_TODAY, getDayGroup(at(paris, 2026, 12, 3, 0, 1), now, paris))
        assertEquals(DAY_GROUP_TODAY, getDayGroup(now, now, paris))
    }

    @Test
    fun dayBeforeIsYesterday() {
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 12, 2, 23, 59), now, paris))
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 12, 2, 0, 0), now, paris))
    }

    @Test
    fun twoDaysBackAndMoreIsOlder() {
        assertEquals(DAY_GROUP_OTHER, getDayGroup(at(paris, 2026, 12, 1, 23, 59), now, paris))
        assertEquals(DAY_GROUP_OTHER, getDayGroup(at(paris, 2025, 12, 3, 12), now, paris))
    }

    @Test
    fun calendarDaysNotSpansOfHours() {
        // Ten minutes before midnight and ten past: twenty minutes apart, yet yesterday.
        val justAfterMidnight = at(paris, 2026, 12, 3, 0, 10)
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 12, 2, 23, 50), justAfterMidnight, paris))
        // Thirty hours apart within two calendar days: yesterday still.
        val lateEvening = at(paris, 2026, 12, 3, 23, 0)
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 12, 2, 1, 0), lateEvening, paris))
    }

    @Test
    fun theZoneDecidesTheDay() {
        // 2026-12-02 20:00 in Paris is 2026-12-03 04:00 in Tokyo: yesterday in Paris, today in Tokyo, at Paris's noon.
        val call = at(paris, 2026, 12, 2, 20)
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(call, now, paris))
        assertEquals(DAY_GROUP_TODAY, getDayGroup(call, now, tokyo))
    }

    @Test
    fun daylightSavingNightCountsOneDay() {
        // The night summer time ends in Paris (2026-10-25, 25 hours long): the day before is yesterday.
        val afterChange = at(paris, 2026, 10, 25, 23, 30)
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 10, 24, 0, 30), afterChange, paris))
        assertEquals(DAY_GROUP_TODAY, getDayGroup(at(paris, 2026, 10, 25, 0, 30), afterChange, paris))
    }

    @Test
    fun aCallAheadOfTheClockCountsByItsDistance() {
        // DateUtils' getDayDifference is absolute: a call a day ahead (a clock moved back) is under "Yesterday".
        assertEquals(DAY_GROUP_YESTERDAY, getDayGroup(at(paris, 2026, 12, 4, 9), now, paris))
    }
}
