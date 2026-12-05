package com.yaz.dialer.feature.recents

import android.app.Application
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yaz.dialer.screenshot.FIXED_NOW
import java.time.LocalDate
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The day labels read the tests' clock: in the classes Robolectric instruments (com.yaz.dialer), a call to
 * System.currentTimeMillis answers ShadowSystem.currentTimeMillis, the paused looper's clock that
 * SystemClock.setCurrentTimeMillis moves, so today() is FIXED_NOW's date whatever day the build runs.
 * https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowSystem.java#currentTimeMillis
 * The clock and the zone are set as ScreenshotBase's fixedClock sets them (UTC, FIXED_NOW, the zone put back after).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36], instrumentedPackages = ["com.yaz.dialer"])
class CallTextTest {

    private var zone: TimeZone? = null

    @Before
    fun fixClock() {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        SystemClock.setCurrentTimeMillis(FIXED_NOW)
    }

    @After
    fun putZoneBack() {
        TimeZone.setDefault(zone)
    }

    // FIXED_NOW is 2026-12-03 at 12:00 UTC.
    @Test
    fun todayIsTheFixedClocksDate() {
        assertEquals(LocalDate.of(2026, 12, 3), today())
    }

    @Test
    fun theDayBeforeReadsYesterday() {
        assertEquals("Yesterday", dayLabel(today().minusDays(1)))
    }

    @Test
    fun theFixedDayReadsToday() {
        assertEquals("Today", dayLabel(today()))
    }
}
